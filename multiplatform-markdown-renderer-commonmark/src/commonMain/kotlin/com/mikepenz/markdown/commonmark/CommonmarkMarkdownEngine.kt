package com.mikepenz.markdown.commonmark

import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.parser.MarkdownNode.Block
import com.mikepenz.markdown.parser.MarkdownNode.Inline
import com.mikepenz.markdown.utils.EntityConverter
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.alerts.Alert
import org.commonmark.ext.gfm.alerts.AlertsExtension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.latex.LatexInlineContentParser
import org.commonmark.ext.latex.LatexNode
import org.commonmark.ext.latex.block.LatexBlock
import org.commonmark.ext.latex.block.LatexBlockParser
import org.commonmark.ext.latex.block.LatexBlockParserFactory
import org.commonmark.ext.latex.block.LatexBlockType
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.CustomNode
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.LinkReferenceDefinition
import org.commonmark.node.Node
import org.commonmark.node.Nodes
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.SourceSpans
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.InlineParserContext
import org.commonmark.parser.Parser
import org.commonmark.parser.beta.InlineContentParser
import org.commonmark.parser.beta.InlineContentParserFactory
import org.commonmark.parser.beta.InlineParserState
import org.commonmark.parser.beta.LinkInfo
import org.commonmark.parser.beta.LinkProcessor
import org.commonmark.parser.beta.LinkResult
import org.commonmark.parser.beta.ParsedInline
import org.commonmark.parser.beta.Scanner
import org.commonmark.parser.block.BlockParserFactory
import org.commonmark.parser.block.BlockStart
import org.commonmark.parser.block.MatchedBlockParser
import org.commonmark.parser.block.ParserState
import org.commonmark.parser.delimiter.DelimiterProcessor
import org.commonmark.parser.delimiter.DelimiterRun

/**
 * Parses GitHub Flavored Markdown, `==highlights==` and formulas (`$x$`, `$$x$$`, `\(x\)`, `\[x\]`) with
 * [commonmark-kotlin](https://github.com/fjankowski-bliro/commonmark-kotlin).
 *
 * A stream parses the whole text again for every chunk.
 *
 * shortcut: `[a [b]](c)` is a link to `b` and not to `c`, even if `b` is not defined, as the parser allows no links in links
 * and doesn't tell [ReferenceProcessor] what surrounds a reference; needs a change in commonmark-kotlin
 */
class CommonmarkMarkdownEngine : MarkdownEngine {
    override fun parse(content: String): MarkdownNode.Document =
        MarkdownNode.Document(0, content.length, CommonmarkNodeConverter(content).blocks(parser(content).parse(content)))

    private fun parser(content: String) = Parser.builder()
        .extensions(
            listOf(
                AlertsExtension.create(),
                AutolinkExtension.create(),
                StrikethroughExtension.builder().requireTwoTildes(true).build(),
                TablesExtension.create(),
                TaskListItemsExtension.create(),
            ),
        )
        .customBlockParserFactory(FormulaBlockFactory(content))
        .customInlineContentParserFactory(FormulaFactory)
        .customDelimiterProcessor(HighlightProcessor)
        .linkProcessor(ReferenceProcessor)
        .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
        .build()
}

/**
 * Starts a formula only if it is closed before the next blank line, unlike `LatexExtension`. Otherwise everything after an
 * escaped link such as `\[a](b)` would become a formula.
 */
private class FormulaBlockFactory(private val source: String) : BlockParserFactory {
    /** @param end The position of the closing marker, or else of the blank line. */
    private class Scan(val end: Int, val isClosed: Boolean)

    private val factory = LatexBlockParserFactory()
    private val scans = mutableMapOf<LatexBlockType, Scan>()

    override fun tryStart(state: ParserState, matchedBlockParser: MatchedBlockParser): BlockStart? {
        val lineStart = state.line.sourceSpan?.inputIndex ?: 0
        val start = lineStart + state.nextNonSpaceIndex
        val type = LatexBlockType.entries.firstOrNull { source.startsWith(it.openingDelimiter, start) }
        if (type != null) {
            // The last result also applies to everything before its end, so no text is searched twice
            val scan = scans[type]?.takeIf { start < it.end || start == it.end && state.activeBlockParser is LatexBlockParser }
                ?: scan(start + type.openingDelimiter.length, type.closingDelimiter, quotes = source.substring(lineStart, start).count { it == '>' })
            scans[type] = scan
            if (!scan.isClosed) return BlockStart.none()
        }
        return factory.tryStart(state, matchedBlockParser)
    }

    /** Looks for a [marker] at the start or end of a line, as the parser ignores all others. */
    private fun scan(start: Int, marker: String, quotes: Int): Scan {
        var index = start
        while (true) {
            val lineEnd = source.indexOf('\n', index).let { if (it == -1) source.length else it }
            if (index != start) {
                var markers = 0
                while (index < lineEnd && (source[index] in " \t\r" || source[index] == '>' && markers++ < quotes)) index++
                if (index == lineEnd) return Scan(index, isClosed = false)
                if (source.startsWith(marker, index)) return Scan(index, isClosed = true)
            }
            val line = source.substring(index, lineEnd).trimEnd()
            val beforeMarker = line.removeSuffix(marker)
            val isEscaped = beforeMarker.takeLastWhile { it == '\\' }.length % 2 == 1
            if (beforeMarker.length < line.length && !isEscaped) return Scan(index + beforeMarker.length, isClosed = true)
            if (lineEnd == source.length) return Scan(lineEnd, isClosed = false)
            index = lineEnd + 1
        }
    }
}

/** Ignores formulas that end within inline code, as in "$5 for `$x`". */
private object FormulaFactory : InlineContentParserFactory {
    private val factory = LatexInlineContentParser.Factory()
    override val triggerCharacters = factory.triggerCharacters

    override fun create(): InlineContentParser {
        val parser = factory.create()
        var ignored = 0
        return object : InlineContentParser {
            override fun tryParse(inlineParserState: InlineParserState): ParsedInline? {
                val scanner = inlineParserState.scanner()
                val start = scanner.position
                val formula = parser.tryParse(inlineParserState) ?: return null
                // shortcut: only the first 100 in a block, as each one can search the rest of it; remember the end if that is too few
                if (ignored >= 100) return formula
                val isInCode = scanner.getSource(start, scanner.position).content.count { it == '`' } % 2 == 1
                if (!isInCode) return formula
                ignored++
                return ParsedInline.none()
            }
        }
    }
}

/** Inline elements in more than this many others are shown as their source, as [MarkdownEngine] asks for. */
private const val MAX_NESTING_DEPTH = 50

private class HighlightNode : CustomNode()

private object HighlightProcessor : DelimiterProcessor {
    override val openingCharacter = '='
    override val closingCharacter = '='
    override val minLength = 2

    override fun process(openingRun: DelimiterRun, closingRun: DelimiterRun): Int {
        if (openingRun.length() != 2 || closingRun.length() != 2) return 0
        val opener = openingRun.opener
        // Like the default engine, keep comparisons such as `==a=b==`
        if (Nodes.between(opener, closingRun.closer).any { it is Text && '=' in it.literal }) return 0
        val highlight = HighlightNode()
        val spans = SourceSpans()
        spans.addAllFrom(openingRun.getOpeners(2))
        Nodes.between(opener, closingRun.closer).forEach {
            highlight.appendChild(it)
            spans.addAll(it.sourceSpans)
        }
        spans.addAllFrom(closingRun.getClosers(2))
        highlight.sourceSpans = spans.sourceSpans
        opener.insertAfter(highlight)
        return 2
    }
}

/** A link or image that the parser would replace with its destination, or with text if it is not defined. */
private class ReferenceNode(val label: String, val isImage: Boolean) : CustomNode()

private object ReferenceProcessor : LinkProcessor {
    private val checkboxes = setOf(" ", "x", "X")

    override fun process(linkInfo: LinkInfo, scanner: Scanner, context: InlineParserContext): LinkResult? {
        if (linkInfo.destination() != null) return LinkResult.none()
        val label = linkInfo.label()?.ifEmpty { null } ?: linkInfo.text(scanner)
        // The extension for tasks only finds checkboxes that are still text
        if (linkInfo.label() == null && label in checkboxes) return LinkResult.none()
        val isImage = linkInfo.marker()?.literal == "!"
        val result = LinkResult.wrapTextIn(ReferenceNode(label, isImage), scanner.position)
        return if (isImage) result.includeMarker() else result
    }
}

private class CommonmarkNodeConverter(private val source: String) {

    fun blocks(parent: Node): List<Block> = parent.children().mapNotNull(::block)

    private fun block(node: Node): Block? {
        // Only nodes without content of their own, such as the marker of a task
        if (node.sourceSpans.isEmpty()) return null
        val start = node.start
        val end = node.end
        return when (node) {
            is Paragraph -> MarkdownNode.Paragraph(start, end, inlines(node))
            // Only the heading with an underline has more than one line
            is Heading -> MarkdownNode.Heading(start, end, node.level, inlines(node), setext = '\n' in source.substring(start, end))
            is BlockQuote -> MarkdownNode.BlockQuote(start, end, blocks(node))
            is Alert -> MarkdownNode.Alert(start, end, MarkdownAlertType.valueOf(node.type.uppercase()), blocks(node))
            is BulletList -> MarkdownNode.BulletList(start, end, node.children().map(::listItem))
            is OrderedList -> MarkdownNode.OrderedList(start, end, node.markerStartNumber ?: 1, node.children().map(::listItem))
            is FencedCodeBlock -> MarkdownNode.FencedCode(start, end, node.info?.ifEmpty { null }, node.literal.orEmpty().removeSuffix("\n"))
            is IndentedCodeBlock -> MarkdownNode.IndentedCode(start, end, node.literal.removeSuffix("\n"))
            is HtmlBlock -> MarkdownNode.HtmlBlock(start, end, node.literal.orEmpty())
            is LinkReferenceDefinition -> MarkdownNode.LinkDefinition(start, end, label(node.label), node.destination.orEmpty())
            is ThematicBreak -> MarkdownNode.HorizontalRule(start, end)
            // The other engines have formulas within paragraphs only
            is LatexBlock -> MarkdownNode.Paragraph(start, end, listOf(MarkdownNode.Math(start, end, node.latex, display = true)))
            is TableBlock -> {
                val rows = node.children().flatMap { it.children() }.map { tableRow(it as TableRow) }
                MarkdownNode.Table(start, end, rows.first(), rows.drop(1))
            }

            else -> null
        }
    }

    private fun listItem(node: Node): MarkdownNode.ListItem {
        val task = node.firstChild as? TaskListItemMarker
        val children = blocks(node)
        return MarkdownNode.ListItem(
            start = node.start,
            end = node.end,
            // The parser only knows the marker of the first item
            marker = source.substring(node.start, node.end).trimStart().takeWhile { !it.isWhitespace() },
            checked = task?.isChecked,
            children = if (task != null) children.withoutCheckbox() else children,
        )
    }

    /** The checkbox is missing from the text, but still part of its position. */
    private fun List<Block>.withoutCheckbox(): List<Block> {
        val paragraph = firstOrNull() as? MarkdownNode.Paragraph ?: return this
        var start = source.indexOf(']', paragraph.start) + 1
        while (source.getOrNull(start)?.isSpace == true) start++
        val inlines = paragraph.children.mapIndexed { index, inline -> if (index == 0 && inline is MarkdownNode.Text) inline.copy(start = start) else inline }
        return listOf(paragraph.copy(start = start, children = inlines)) + drop(1)
    }

    private fun tableRow(node: TableRow) = MarkdownNode.TableRow(
        start = node.start,
        end = node.end,
        children = node.children().map { cell ->
            // Cells that are missing in the source have no position
            if (cell.sourceSpans.isEmpty()) MarkdownNode.TableCell(node.end, node.end, emptyList())
            else MarkdownNode.TableCell(cell.start, cell.end, inlines(cell))
        },
    )

    /**
     * @param inLink Whether to turn links into text, as links can't contain links.
     * @param depth In how many inline elements the content of [parent] is.
     */
    private fun inlines(parent: Node, inLink: Boolean = false, depth: Int = 0): List<Inline> {
        if (depth > MAX_NESTING_DEPTH) {
            val children = parent.children().filter { it.sourceSpans.isNotEmpty() }
            return if (children.isEmpty()) emptyList() else listOf(sourceText(children.first().start, children.last().end))
        }
        val result = mutableListOf<Inline>()

        fun add(inline: Inline) {
            val previous = result.lastOrNull()
            if (previous is MarkdownNode.Text && inline is MarkdownNode.Text) {
                result[result.lastIndex] = MarkdownNode.Text(previous.start, inline.end, previous.text + inline.text)
            } else {
                result += inline
            }
        }

        // Line breaks have no position, so look for them after what precedes them
        var position = if (parent.sourceSpans.isEmpty()) 0 else parent.start
        parent.children().forEach { node ->
            when (node) {
                is SoftLineBreak -> {
                    val lineBreak = source.indexOf('\n', position)
                    result += MarkdownNode.SoftBreak(lineBreak, lineBreak + 1)
                }

                is HardLineBreak -> result += MarkdownNode.HardBreak(result.lastOrNull()?.end ?: position, source.indexOf('\n', position))
                is Text -> if (node.literal.isNotEmpty()) add(text(node))
                is ReferenceNode -> when {
                    node.isImage -> add(image(node, LinkTarget.Reference(label(node.label)), depth))
                    inLink -> {
                        // Within a link, `[1]` is most likely just text
                        val children = inlines(node, inLink = true, depth = depth + 1)
                        if (children.isNotEmpty()) {
                            add(sourceText(node.start, children.first().start))
                            children.forEach(::add)
                            add(sourceText(children.last().end, node.end))
                        }
                    }

                    else -> add(MarkdownNode.Link(node.start, node.end, LinkTarget.Reference(label(node.label)), inlines(node, depth = depth + 1)))
                }

                is Link ->
                    if (inLink) inlines(node, inLink = true, depth = depth + 1).forEach(::add)
                    else add(MarkdownNode.Link(node.start, node.end, LinkTarget.Url(node.destination.orEmpty()), inlines(node, inLink = true, depth = depth + 1)))

                is Image -> add(image(node, LinkTarget.Url(node.destination.orEmpty()), depth))
                is Emphasis -> add(MarkdownNode.Emphasis(node.start, node.end, inlines(node, inLink, depth + 1)))
                is StrongEmphasis -> add(MarkdownNode.Strong(node.start, node.end, inlines(node, inLink, depth + 1)))
                is Strikethrough -> add(MarkdownNode.Strikethrough(node.start, node.end, inlines(node, inLink, depth + 1)))
                is HighlightNode -> add(MarkdownNode.Highlight(node.start, node.end, inlines(node, inLink, depth + 1)))
                is Code -> add(MarkdownNode.CodeSpan(node.start, node.end, node.literal))
                is HtmlInline -> add(MarkdownNode.HtmlInline(node.start, node.end, node.literal))
                is LatexNode -> add(MarkdownNode.Math(node.start, node.end, node.latex, display = node.openingDelimiter == "$$"))
            }
            position = if (node.sourceSpans.isEmpty()) result.lastOrNull()?.end ?: position else node.end
        }
        return result
    }

    private fun text(node: Text): MarkdownNode.Text {
        // Spaces before a line break are missing from the text, but still part of its position
        var end = node.end
        if (!node.literal.last().isWhitespace()) while (end > node.start && source[end - 1].isSpace) end--
        return MarkdownNode.Text(node.start, end, node.literal.replace(SPACES, " "))
    }

    private fun sourceText(start: Int, end: Int) = MarkdownNode.Text(start, end, source.substring(start, end))

    private fun image(node: Node, target: LinkTarget, depth: Int) =
        MarkdownNode.Image(node.start, node.end, target, inlines(node, inLink = true, depth = depth + 1).plainText().ifBlank { null })

    private fun List<Inline>.plainText(): String = joinToString("") {
        when (it) {
            is MarkdownNode.Text -> it.text
            is MarkdownNode.CodeSpan -> it.code
            is MarkdownNode.Math -> it.formula
            is MarkdownNode.Image -> it.alt.orEmpty()
            is MarkdownNode.SoftBreak, is MarkdownNode.HardBreak -> " "
            else -> it.children.filterIsInstance<Inline>().plainText()
        }
    }

    /** Keeps entities, as described in [LinkTarget.Reference]. */
    private fun label(raw: String) = EntityConverter.replaceEntities(raw, processEntities = false, processEscapes = true)

    private fun Node.children(): List<Node> = generateSequence(firstChild) { it.next }.toList()

    private val Node.start: Int
        get() = sourceSpans.first().inputIndex

    private val Node.end: Int
        get() = sourceSpans.last().let { it.inputIndex + it.length }

    private val Char.isSpace: Boolean
        get() = this == ' ' || this == '\t' || this == '\r'

    private companion object {
        val SPACES = Regex(" {2,}")
    }
}
