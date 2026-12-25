package com.mikepenz.markdown.parser

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.parser.MarkdownNode.Block
import com.mikepenz.markdown.parser.MarkdownNode.Inline
import com.mikepenz.markdown.utils.EntityConverter
import com.mikepenz.markdown.utils.MAX_NESTING_DEPTH
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.EmptyStreamingMarkdownFile
import org.intellij.markdown.parser.MarkdownParser

/**
 * A [MarkdownEngine] based on [JetBrains' parser](https://github.com/JetBrains/markdown).
 *
 * Elements that a custom [flavour] adds become [JetBrainsBlock]s and [JetBrainsInline]s.
 *
 * @param parser Used by [parse] only, as [openStream] needs a parser of its own.
 */
@Stable
class JetBrainsMarkdownEngine(
    private val flavour: MarkdownFlavourDescriptor = GFMFlavourDescriptor(),
    private val parser: MarkdownParser = MarkdownParser(flavour, cancellationToken = CancellationToken.NonCancellable),
) : MarkdownEngine {
    override fun parse(content: String): MarkdownNode.Document {
        val root = parser.buildMarkdownTreeFromString(content as CharSequence)
        return MarkdownNode.Document(0, content.length, JetBrainsNodeConverter(content).blocks(root.children))
    }

    override fun openStream(): MarkdownStream = JetBrainsMarkdownStream(flavour)
}

/** A block whose [type] was added by a custom flavour. */
@Immutable
data class JetBrainsBlock(
    override val start: Int,
    override val end: Int,
    val type: IElementType,
    override val children: List<MarkdownNode>,
) : MarkdownNode.CustomBlock {
    override fun movedBy(offset: Int) = copy(start = start + offset, end = end + offset, children = children.map { it.movedBy(offset) })
}

/** Inline content whose [type] was added by a custom flavour. */
@Immutable
data class JetBrainsInline(
    override val start: Int,
    override val end: Int,
    val type: IElementType,
    override val children: List<Inline>,
) : MarkdownNode.CustomInline {
    override fun movedBy(offset: Int) = copy(start = start + offset, end = end + offset, children = children.map { it.movedBy(offset) })
}

private class JetBrainsMarkdownStream(flavour: MarkdownFlavourDescriptor) : MarkdownStream {
    private val content = StringBuilder()
    private val file = EmptyStreamingMarkdownFile(flavour)
    private val converter = JetBrainsNodeConverter(content)
    private val stable = mutableListOf<Block>()
    private var convertedChildren = 0

    override fun append(chunk: String): MarkdownStream.Snapshot {
        content.append(chunk)
        file.append(chunk)

        val stableChildren = file.stableChildren
        stable += converter.blocks(stableChildren.subList(convertedChildren, stableChildren.size))
        convertedChildren = stableChildren.size
        return MarkdownStream.Snapshot(stable.toList(), converter.blocks(file.unstableTail))
    }
}

/** Without the first and last node, e.g. the brackets of a link. */
private fun List<ASTNode>.innerList(): List<ASTNode> = subList(1, size - 1)

private class JetBrainsNodeConverter(private val source: CharSequence) {

    fun blocks(nodes: List<ASTNode>): List<Block> = nodes.mapNotNull { knownBlock(it) ?: otherBlock(it) }

    private fun knownBlock(node: ASTNode): Block? {
        val start = node.startOffset
        val end = node.blockEnd
        return when (node.type) {
            MarkdownElementTypes.PARAGRAPH -> MarkdownNode.Paragraph(start, end, line(node))
            MarkdownElementTypes.ATX_1 -> heading(node, 1)
            MarkdownElementTypes.ATX_2 -> heading(node, 2)
            MarkdownElementTypes.ATX_3 -> heading(node, 3)
            MarkdownElementTypes.ATX_4 -> heading(node, 4)
            MarkdownElementTypes.ATX_5 -> heading(node, 5)
            MarkdownElementTypes.ATX_6 -> heading(node, 6)
            MarkdownElementTypes.SETEXT_1 -> heading(node, 1, setext = true)
            MarkdownElementTypes.SETEXT_2 -> heading(node, 2, setext = true)
            MarkdownElementTypes.BLOCK_QUOTE -> MarkdownNode.BlockQuote(start, end, blocks(node.children))
            MarkdownElementTypes.UNORDERED_LIST -> MarkdownNode.BulletList(start, end, listItems(node))
            MarkdownElementTypes.ORDERED_LIST -> {
                val items = listItems(node)
                val firstNumber = items.firstOrNull()?.marker?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 1
                MarkdownNode.OrderedList(start, end, firstNumber, items)
            }

            MarkdownElementTypes.CODE_FENCE -> {
                val info = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)?.let { unescape(it.raw).trim() }
                MarkdownNode.FencedCode(start, end, info?.ifEmpty { null }, fencedCode(node))
            }

            MarkdownElementTypes.CODE_BLOCK ->
                MarkdownNode.IndentedCode(start, end, codeLines(node.children).joinToString("\n") { it.replaceFirst(CODE_INDENT, "") })

            MarkdownElementTypes.HTML_BLOCK -> MarkdownNode.HtmlBlock(start, end, literal(node.children))
            MarkdownElementTypes.LINK_DEFINITION -> MarkdownNode.LinkDefinition(
                start = start,
                end = end,
                label = node.findChildOfType(MarkdownElementTypes.LINK_LABEL)?.let(::label).orEmpty(),
                destination = destination(node),
            )

            MarkdownTokenTypes.HORIZONTAL_RULE -> MarkdownNode.HorizontalRule(start, end)
            GFMElementTypes.TABLE -> node.findChildOfType(GFMElementTypes.HEADER)?.let { header ->
                val headerRow = tableRow(header)
                val rows = node.children.filter { it.type == GFMElementTypes.ROW }.map { tableRow(it, headerRow.children.size) }
                MarkdownNode.Table(start, end, headerRow, rows)
            }

            GFMElementTypes.ALERT -> node.findChildOfType(GFMTokenTypes.ALERT_TITLE)?.let { MarkdownAlertType.from(it.raw) }?.let { type ->
                MarkdownNode.Alert(start, end, type, blocks(node.children))
            }

            else -> null
        }
    }

    private fun otherBlock(node: ASTNode): Block? = when {
        node.type in BLOCK_SYNTAX -> null
        node.children.isEmpty() -> MarkdownNode.Paragraph(node.startOffset, node.blockEnd, inlines(listOf(node), trim = true))
        else -> JetBrainsBlock(
            start = node.startOffset,
            end = node.blockEnd,
            type = node.type,
            children = node.children.mapNotNull(::knownBlock).ifEmpty { line(node) },
        )
    }

    private fun heading(node: ASTNode, level: Int, setext: Boolean = false): Block {
        val content = node.findChildOfType(if (setext) MarkdownTokenTypes.SETEXT_CONTENT else MarkdownTokenTypes.ATX_CONTENT)
        return MarkdownNode.Heading(node.startOffset, node.blockEnd, level, content?.let(::line).orEmpty(), setext)
    }

    private fun listItems(node: ASTNode) = node.children.filter { it.type == MarkdownElementTypes.LIST_ITEM }.map { item ->
        val marker = item.children.firstOrNull { it.type == MarkdownTokenTypes.LIST_BULLET || it.type == MarkdownTokenTypes.LIST_NUMBER }
        MarkdownNode.ListItem(
            start = item.startOffset,
            end = item.blockEnd,
            marker = marker?.raw?.trim().orEmpty(),
            checked = item.findChildOfType(GFMTokenTypes.CHECK_BOX)?.raw?.contains("[x]", ignoreCase = true),
            children = blocks(item.children),
        )
    }

    private fun tableRow(node: ASTNode, columns: Int = 0): MarkdownNode.TableRow {
        val cells = node.children.mapIndexedNotNull { index, cell ->
            when {
                cell.type != GFMTokenTypes.CELL -> null
                // The parser reports empty cells at the start of the document
                cell.children.isEmpty() -> (node.children.getOrNull(index - 1)?.endOffset ?: node.startOffset).let { MarkdownNode.TableCell(it, it, emptyList()) }
                else -> MarkdownNode.TableCell(cell.startOffset, cell.endOffset, line(cell))
            }
        }
        val end = node.blockEnd
        val missing = List((columns - cells.size).coerceAtLeast(0)) { MarkdownNode.TableCell(end, end, emptyList()) }
        return MarkdownNode.TableRow(node.startOffset, end, cells + missing)
    }

    private fun fencedCode(node: ASTNode): String {
        // An indented fence takes the same indentation off its lines
        val indent = node.children.first().raw.takeWhile { it == ' ' }.length
        val lines = codeLines(node.children.dropWhile { it.type != MarkdownTokenTypes.EOL }.drop(1).filter { it.type != MarkdownTokenTypes.CODE_FENCE_END })
        return lines.joinToString("\n") { it.drop(it.take(indent).takeWhile { char -> char == ' ' }.length) }
    }

    // The parser counts the first half of a Windows line break as content
    private fun codeLines(nodes: List<ASTNode>) = literal(nodes).removeSuffix("\n").removeSuffix("\r").lines()

    /** The source without the markers and indentation of surrounding quotes and lists. */
    private fun literal(nodes: List<ASTNode>) = nodes
        .filter { it.type != MarkdownTokenTypes.BLOCK_QUOTE && it.type != MarkdownTokenTypes.WHITE_SPACE }
        .joinToString("") { it.raw }

    /** The content of a paragraph, heading or table cell. */
    private fun line(node: ASTNode): List<Inline> = inlines(node.children, trim = true)

    /**
     * @param trim Whether to remove spaces at the start and end, those around line breaks are always removed.
     * @param inLink Whether to turn links into text, as links can't contain links.
     * @param depth In how many other inline elements the [nodes] are.
     */
    private fun inlines(nodes: List<ASTNode>, trim: Boolean = false, inLink: Boolean = false, depth: Int = 0): List<Inline> {
        if (depth > MAX_NESTING_DEPTH && nodes.isNotEmpty()) {
            val start = nodes.first().startOffset
            val end = nodes.last().endOffset
            return listOf(MarkdownNode.Text(start, end, source.substring(start, end)))
        }
        val result = mutableListOf<Inline>()
        // The parser splits text into many tokens, collect them until something else follows
        var textStart = -1
        var textEnd = -1

        fun addText(start: Int, end: Int, text: String) {
            val previous = result.lastOrNull()
            if (previous is MarkdownNode.Text) {
                result[result.lastIndex] = MarkdownNode.Text(previous.start, end, previous.text + text)
            } else {
                result += MarkdownNode.Text(start, end, text)
            }
        }

        fun finishText(trimEnd: Boolean = false) {
            if (textStart == -1) return
            val previous = result.lastOrNull()
            val trimStart = if (previous == null) trim else previous is MarkdownNode.SoftBreak || previous is MarkdownNode.HardBreak
            if (trimStart) while (textStart < textEnd && source[textStart].isSpace) textStart++
            if (trimEnd) while (textStart < textEnd && source[textEnd - 1].isSpace) textEnd--
            if (textStart < textEnd) addText(textStart, textEnd, unescape(source.substring(textStart, textEnd)))
            textStart = -1
        }

        fun add(inline: Inline) {
            finishText()
            result += inline
        }

        /** @param inner The [node] without its delimiters. */
        fun addAutoLink(start: Int, end: Int, inner: ASTNode, prefix: String = "") {
            finishText()
            // Unlike in other text, a backslash is just a character here
            val text = EntityConverter.replaceEntities(inner.raw, processEntities = true, processEscapes = false)
            if (inLink) {
                addText(start, end, text)
            } else {
                // Without a scheme there is nothing to open the link with
                val scheme = if (text.startsWith("www.", ignoreCase = true)) "http://" else prefix
                val children = listOf(MarkdownNode.Text(inner.startOffset, inner.endOffset, text))
                result += MarkdownNode.Link(start, end, LinkTarget.Url(scheme + text), children)
            }
        }

        nodes.forEachIndexed { index, node ->
            val start = node.startOffset
            val end = node.endOffset
            val previousType = nodes.getOrNull(index - 1)?.type
            val nextType = nodes.getOrNull(index + 1)?.type
            when (node.type) {
                MarkdownTokenTypes.BLOCK_QUOTE -> finishText()
                MarkdownTokenTypes.HARD_LINE_BREAK -> {
                    finishText(trimEnd = true)
                    result += MarkdownNode.HardBreak(start, end)
                }

                MarkdownTokenTypes.EOL -> if (previousType != MarkdownTokenTypes.HARD_LINE_BREAK) {
                    finishText(trimEnd = true)
                    result += MarkdownNode.SoftBreak(start, end)
                }

                MarkdownElementTypes.EMPH -> add(MarkdownNode.Emphasis(start, end, inlines(node.children.innerList(), inLink = inLink, depth = depth + 1)))
                MarkdownElementTypes.STRONG -> add(MarkdownNode.Strong(start, end, inlines(node.withoutDelimiters(2), inLink = inLink, depth = depth + 1)))
                GFMElementTypes.STRIKETHROUGH -> add(MarkdownNode.Strikethrough(start, end, inlines(node.withoutDelimiters(2), inLink = inLink, depth = depth + 1)))
                GFMElementTypes.HIGHLIGHT -> add(MarkdownNode.Highlight(start, end, inlines(node.withoutDelimiters(2), inLink = inLink, depth = depth + 1)))
                MarkdownElementTypes.CODE_SPAN -> add(MarkdownNode.CodeSpan(start, end, codeSpan(node)))
                GFMElementTypes.INLINE_MATH -> add(MarkdownNode.Math(start, end, node.raw.removeSurrounding("$"), display = false))
                GFMElementTypes.BLOCK_MATH -> add(MarkdownNode.Math(start, end, node.raw.removeSurrounding("$$"), display = true))
                MarkdownTokenTypes.HTML_TAG -> add(MarkdownNode.HtmlInline(start, end, node.raw))
                MarkdownElementTypes.IMAGE -> add(image(node, depth))

                in LINKS -> {
                    // An undefined reference is just text, so URLs in it have to stay links
                    val children = inlines(linkText(node), inLink = inLink || node.type == MarkdownElementTypes.INLINE_LINK, depth = depth + 1)
                    if (inLink) {
                        finishText()
                        // Within a link, `[1]` is most likely just text
                        val isText = node.type != MarkdownElementTypes.INLINE_LINK && children.isNotEmpty()
                        if (isText) addText(start, children.first().start, source.substring(start, children.first().start))
                        children.forEach { if (it is MarkdownNode.Text) addText(it.start, it.end, it.text) else result += it }
                        if (isText) addText(children.last().end, end, source.substring(children.last().end, end))
                    } else {
                        add(MarkdownNode.Link(start, end, linkTarget(node), children))
                    }
                }

                MarkdownElementTypes.AUTOLINK -> addAutoLink(start, end, node.children.getOrNull(1) ?: node)
                GFMTokenTypes.GFM_AUTOLINK -> addAutoLink(start, end, node)
                // Email addresses are siblings of their angle brackets
                MarkdownTokenTypes.EMAIL_AUTOLINK -> addAutoLink(
                    start = if (previousType == MarkdownTokenTypes.LT) start - 1 else start,
                    end = if (nextType == MarkdownTokenTypes.GT) end + 1 else end,
                    inner = node,
                    prefix = "mailto:",
                )

                else -> when {
                    node.type == MarkdownTokenTypes.LT && nextType == MarkdownTokenTypes.EMAIL_AUTOLINK -> Unit
                    node.type == MarkdownTokenTypes.GT && previousType == MarkdownTokenTypes.EMAIL_AUTOLINK -> Unit
                    node.children.isNotEmpty() -> add(JetBrainsInline(start, end, node.type, inlines(node.children, inLink = inLink, depth = depth + 1)))
                    else -> {
                        // Several spaces are shown as one, start over at the last of them
                        val isSpace = node.type == MarkdownTokenTypes.WHITE_SPACE
                        if (isSpace && end - start > 1) finishText()
                        if (textStart == -1) textStart = if (isSpace) end - 1 else start
                        textEnd = end
                    }
                }
            }
        }
        finishText(trimEnd = trim)
        return result
    }

    private fun codeSpan(node: ASTNode): String {
        var lineStart = false
        val code = node.children.innerList().filterNot { child ->
            // Quote markers and indentation of a continuation line are not part of the code
            val linePrefix = lineStart && (child.type == MarkdownTokenTypes.BLOCK_QUOTE || child.type == MarkdownTokenTypes.WHITE_SPACE)
            if (!linePrefix) lineStart = child.type == MarkdownTokenTypes.EOL
            // The first half of a Windows line break is its own token, which would hide the line break from the check above
            linePrefix || child.raw == "\r"
        }.joinToString("") { it.raw.replace("\r", "") }
        // One space or line break on both sides separates the code from its backticks: `` `code` ``
        val padded = code.any { it !in " \n" } && code.first() in " \n" && code.last() in " \n"
        val inner = if (padded) code.substring(1, code.length - 1) else code
        // The only escape that also works in code, but just in tables
        val inTable = generateSequence(node.parent) { it.parent }.any { it.type == GFMTokenTypes.CELL }
        return if (inTable) inner.replace("\\|", "|") else inner
    }

    private fun image(node: ASTNode, depth: Int): MarkdownNode.Image {
        val link = node.children.first { it.type in LINKS }
        val alt = inlines(linkText(link), trim = true, inLink = true, depth = depth + 1).plainText()
        return MarkdownNode.Image(node.startOffset, node.endOffset, linkTarget(link), alt.ifBlank { null })
    }

    /** The content between the brackets, for `[label]` that is the label. */
    private fun linkText(link: ASTNode): List<ASTNode> {
        val text = link.findChildOfType(MarkdownElementTypes.LINK_TEXT) ?: link.findChildOfType(MarkdownElementTypes.LINK_LABEL)
        return text?.children?.innerList().orEmpty()
    }

    private fun linkTarget(link: ASTNode): LinkTarget {
        val label = link.findChildOfType(MarkdownElementTypes.LINK_LABEL)
        return if (label != null) LinkTarget.Reference(label(label)) else LinkTarget.Url(destination(link))
    }

    /** Keeps entities, as described in [LinkTarget.Reference]. */
    private fun label(node: ASTNode) =
        EntityConverter.replaceEntities(node.raw.removeSurrounding("[", "]"), processEntities = false, processEscapes = true)

    private fun destination(node: ASTNode): String {
        // A URL in angle brackets is parsed as a link of its own
        val destination = node.findChildOfType(MarkdownElementTypes.LINK_DESTINATION) ?: node.findChildOfType(MarkdownElementTypes.AUTOLINK)
        return unescape(destination?.raw.orEmpty().removeSurrounding("<", ">"))
    }

    private fun List<Inline>.plainText(): String = joinToString("") {
        when (it) {
            is MarkdownNode.Text -> it.text
            is MarkdownNode.CodeSpan -> it.code.replace('\n', ' ')
            is MarkdownNode.Math -> it.formula
            is MarkdownNode.Image -> it.alt.orEmpty()
            is MarkdownNode.SoftBreak, is MarkdownNode.HardBreak -> " "
            else -> it.children.filterIsInstance<Inline>().plainText()
        }
    }

    private fun unescape(text: String) = EntityConverter.replaceEntities(text, processEntities = true, processEscapes = true)

    private val ASTNode.raw: String
        get() = source.substring(startOffset, endOffset)

    /** Code that is missing its closing fence ends with a line break, which must not be part of the block. */
    private val ASTNode.blockEnd: Int
        get() {
            var end = endOffset
            while (end > startOffset && source[end - 1] == '\n') end--
            return end
        }

    private fun ASTNode.withoutDelimiters(count: Int) = children.drop(count).dropLast(count)

    private val Char.isSpace: Boolean
        get() = this == ' ' || this == '\t' || this == '\r'

    private companion object {
        val CODE_INDENT = Regex("^(?: {4}| {0,3}\t| {0,3}$)")

        val LINKS = setOf(
            MarkdownElementTypes.INLINE_LINK,
            MarkdownElementTypes.FULL_REFERENCE_LINK,
            MarkdownElementTypes.SHORT_REFERENCE_LINK,
        )

        /** Tokens between blocks that are not content. */
        val BLOCK_SYNTAX = setOf(
            MarkdownTokenTypes.EOL,
            MarkdownTokenTypes.WHITE_SPACE,
            MarkdownTokenTypes.BLOCK_QUOTE,
            MarkdownTokenTypes.LIST_BULLET,
            MarkdownTokenTypes.LIST_NUMBER,
            GFMTokenTypes.CHECK_BOX,
            GFMTokenTypes.ALERT_TITLE,
        )
    }
}
