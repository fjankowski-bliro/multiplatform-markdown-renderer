package com.mikepenz.markdown.micromark

import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.parser.MarkdownNode.Block
import com.mikepenz.markdown.parser.MarkdownNode.Inline
import kotlin.js.get
import kotlin.js.length

private val options by lazy { parserOptions(gfm(gfmOptions()), gfmFromMarkdown()) }

/**
 * Parses GitHub Flavored Markdown with [micromark](https://github.com/micromark/micromark).
 *
 * A stream parses the whole text again for every chunk. References that the document doesn't define are plain text, so a
 * `ReferenceLinkHandler` can change links but not add them. Highlights such as `==text==` and formulas such as `$x$` are
 * plain text, too.
 */
class MicromarkMarkdownEngine : MarkdownEngine {
    override fun parse(content: String): MarkdownNode.Document =
        MarkdownNode.Document(0, content.length, MdastConverter(content).blocks(fromMarkdown(content, options), content.length))
}

/** Inline elements in more than this many others are shown as their source, as [MarkdownEngine] asks for. */
private const val MAX_NESTING_DEPTH = 50

private class MdastConverter(private val source: String) {

    fun blocks(parent: MdastNode, parentEnd: Int): List<Block> = parent.mapChildren(parentEnd, ::block).filterNotNull()

    /** The parser can return an end that is within the next block, e.g. for code without a closing fence in a list. */
    private fun <T> MdastNode.mapChildren(parentEnd: Int, transform: (MdastNode, end: Int) -> T): List<T> {
        val nodes = childList
        return nodes.mapIndexed { index, node ->
            val limit = nodes.getOrNull(index + 1)?.startOffset ?: parentEnd
            var end = node.endOffset
            if (end > limit) {
                end = limit
                while (end > node.startOffset && source[end - 1] in " \t\r\n>") end--
            }
            transform(node, end)
        }
    }

    private fun block(node: MdastNode, end: Int): Block? {
        val start = node.startOffset
        return when (node.type) {
            "paragraph" -> MarkdownNode.Paragraph(start, end, inlines(node, start, end))
            "heading" -> MarkdownNode.Heading(start, end, node.depth ?: 1, inlines(node, start, end), setext = source[start] != '#')
            "blockquote" -> quoteOrAlert(start, end, blocks(node, end))
            "list" -> {
                val items = node.mapChildren(end, ::listItem)
                if (node.ordered == true) MarkdownNode.OrderedList(start, end, node.start ?: 1, items) else MarkdownNode.BulletList(start, end, items)
            }

            "code" ->
                if (source[start] == '`' || source[start] == '~') {
                    MarkdownNode.FencedCode(start, end, listOfNotNull(node.lang, node.meta).joinToString(" ").ifEmpty { null }, node.value.orEmpty())
                } else {
                    MarkdownNode.IndentedCode(start, end, node.value.orEmpty())
                }

            "html" -> MarkdownNode.HtmlBlock(start, end, node.value.orEmpty())
            "definition" -> MarkdownNode.LinkDefinition(start, end, node.label.orEmpty(), node.url.orEmpty())
            "thematicBreak" -> MarkdownNode.HorizontalRule(start, end)
            "table" -> {
                val rows = node.childList
                val columns = rows.first().childList.size
                MarkdownNode.Table(start, end, tableRow(rows.first(), columns), rows.drop(1).map { tableRow(it, columns) })
            }

            else -> null
        }
    }

    /** The parser doesn't know alerts, they are quotes whose first line is only `[!NOTE]`. */
    private fun quoteOrAlert(start: Int, end: Int, children: List<Block>): Block {
        val inlines = (children.firstOrNull() as? MarkdownNode.Paragraph)?.children.orEmpty()
        val type = (inlines.firstOrNull() as? MarkdownNode.Text)?.takeIf { inlines.size == 1 || inlines[1] is MarkdownNode.SoftBreak }
            ?.let { MarkdownAlertType.from(it.text) }
            ?: return MarkdownNode.BlockQuote(start, end, children)
        val content = inlines.drop(2)
        val paragraph = content.firstOrNull()?.let { MarkdownNode.Paragraph(it.start, children.first().end, content) }
        return MarkdownNode.Alert(start, end, type, listOfNotNull(paragraph) + children.drop(1))
    }

    private fun listItem(node: MdastNode, end: Int) = MarkdownNode.ListItem(
        start = node.startOffset,
        end = end,
        marker = source.substring(node.startOffset, end).takeWhile { !it.isWhitespace() },
        checked = node.checked,
        children = blocks(node, end),
    )

    private fun tableRow(node: MdastNode, columns: Int): MarkdownNode.TableRow {
        val cells = node.childList.take(columns).map { cell ->
            // The position of a cell includes its pipes
            val start = if (source[cell.startOffset] == '|') cell.startOffset + 1 else cell.startOffset
            val hasPipe = cell.endOffset > start && source[cell.endOffset - 1] == '|' && source[cell.endOffset - 2] != '\\'
            val end = if (hasPipe) cell.endOffset - 1 else cell.endOffset
            MarkdownNode.TableCell(start, end, inlines(cell, start, end))
        }
        val missing = List(columns - cells.size) { MarkdownNode.TableCell(node.endOffset, node.endOffset, emptyList()) }
        return MarkdownNode.TableRow(node.startOffset, node.endOffset, cells + missing)
    }

    /** @param depth In how many inline elements the content of [parent] is. */
    private fun inlines(parent: MdastNode, parentStart: Int, parentEnd: Int, depth: Int = 0): List<Inline> {
        val nodes = parent.childList
        val ranges = ranges(nodes, parentStart, parentEnd)
        if (depth > MAX_NESTING_DEPTH && nodes.isNotEmpty()) {
            val start = ranges.first().first
            val end = ranges.last().second
            return listOf(MarkdownNode.Text(start, end, source.substring(start, end)))
        }
        return nodes.zip(ranges) { node, (start, end) -> inline(node, start, end, depth) }.flatten()
    }

    /**
     * The start and end of each of [nodes].
     *
     * The parser finds some links only after parsing, e.g. in `[see http://a.b]`. These and the texts around them have
     * no position, so they are searched in the source.
     */
    private fun ranges(nodes: List<MdastNode>, parentStart: Int, parentEnd: Int): List<Pair<Int, Int>> {
        var position = parentStart
        val found = nodes.mapIndexed { index, node ->
            val range = if (node.position != null) {
                node.startOffset to node.endOffset
            } else {
                val limit = nodes.drop(index + 1).firstOrNull { it.position != null }?.startOffset ?: parentEnd
                val text = node.value ?: node.childList.first().value.orEmpty()
                val start = source.indexOf(text, position)
                if (start == -1 || start + text.length > limit) null else start to start + text.length
            }
            range?.also { position = it.second }
        }
        // The source is different if a text contains entities or escapes, so it gets everything up to the next node
        position = parentStart
        return found.mapIndexed { index, range ->
            val result = range ?: (position to (found.drop(index + 1).firstNotNullOfOrNull { it }?.first ?: parentEnd))
            result.also { position = it.second }
        }
    }

    private fun inline(node: MdastNode, start: Int, end: Int, depth: Int): List<Inline> = when (node.type) {
        "text" -> text(start, end, node.value.orEmpty())
        // Its position includes the line break
        "break" -> listOf(MarkdownNode.HardBreak(start, end - 1))
        "emphasis" -> listOf(MarkdownNode.Emphasis(start, end, inlines(node, start, end, depth + 1)))
        "strong" -> listOf(MarkdownNode.Strong(start, end, inlines(node, start, end, depth + 1)))
        "delete" -> listOf(MarkdownNode.Strikethrough(start, end, inlines(node, start, end, depth + 1)))
        "inlineCode" -> listOf(MarkdownNode.CodeSpan(start, end, node.value.orEmpty()))
        "html" -> listOf(MarkdownNode.HtmlInline(start, end, node.value.orEmpty()))
        "link" -> listOf(MarkdownNode.Link(start, end, LinkTarget.Url(node.url.orEmpty()), inlines(node, start, end, depth + 1)))
        "linkReference" -> listOf(MarkdownNode.Link(start, end, LinkTarget.Reference(node.label.orEmpty()), inlines(node, start, end, depth + 1)))
        "image" -> listOf(MarkdownNode.Image(start, end, LinkTarget.Url(node.url.orEmpty()), node.alt?.ifBlank { null }))
        "imageReference" -> listOf(MarkdownNode.Image(start, end, LinkTarget.Reference(node.label.orEmpty()), node.alt?.ifBlank { null }))
        else -> emptyList()
    }

    /** Splits [value] into its lines, as the parser has no nodes for the line breaks between them. */
    private fun text(start: Int, end: Int, value: String): List<Inline> {
        val lines = value.split('\n').map { it.trimEnd('\r').replace(SPACES, " ") }
        // An entity such as `&#10;` is a line break in the text, but not in the source
        if (source.substring(start, end).count { it == '\n' } != lines.size - 1) return listOf(MarkdownNode.Text(start, end, lines.joinToString(" ")))

        val result = mutableListOf<Inline>()
        var lineStart = start
        lines.forEachIndexed { index, line ->
            val lineBreak = if (index == lines.lastIndex) end else source.indexOf('\n', lineStart)
            var lineEnd = lineBreak
            if (index < lines.lastIndex) while (lineEnd > lineStart && source[lineEnd - 1].isWhitespace()) lineEnd--
            if (line.isNotEmpty()) result += MarkdownNode.Text(lineStart, lineEnd, line)
            if (index < lines.lastIndex) {
                result += MarkdownNode.SoftBreak(lineBreak, lineBreak + 1)
                // Skip the indentation and the markers of quotes
                lineStart = lineBreak + 1
                while (lineStart < end && source[lineStart] in " \t>") lineStart++
            }
        }
        return result
    }

    private val MdastNode.childList: List<MdastNode>
        get() = children?.let { array -> List(array.length) { array[it]!! } }.orEmpty()

    private val MdastNode.startOffset: Int
        get() = position!!.start.offset

    private val MdastNode.endOffset: Int
        get() = position!!.end.offset

    private companion object {
        val SPACES = Regex(" {2,}")
    }
}
