package com.mikepenz.markdown.huarangmeng

import com.hrm.markdown.parser.MarkdownParser
import com.hrm.markdown.parser.ast.Admonition
import com.hrm.markdown.parser.ast.Autolink
import com.hrm.markdown.parser.ast.BlockQuote
import com.hrm.markdown.parser.ast.ContainerNode
import com.hrm.markdown.parser.ast.Emphasis
import com.hrm.markdown.parser.ast.EscapedChar
import com.hrm.markdown.parser.ast.FencedCodeBlock
import com.hrm.markdown.parser.ast.HardLineBreak
import com.hrm.markdown.parser.ast.Heading
import com.hrm.markdown.parser.ast.HtmlBlock
import com.hrm.markdown.parser.ast.HtmlEntity
import com.hrm.markdown.parser.ast.Image
import com.hrm.markdown.parser.ast.IndentedCodeBlock
import com.hrm.markdown.parser.ast.InlineCode
import com.hrm.markdown.parser.ast.InlineHtml
import com.hrm.markdown.parser.ast.LeafNode
import com.hrm.markdown.parser.ast.Link
import com.hrm.markdown.parser.ast.LinkReferenceDefinition
import com.hrm.markdown.parser.ast.ListBlock
import com.hrm.markdown.parser.ast.ListItem
import com.hrm.markdown.parser.ast.Node
import com.hrm.markdown.parser.ast.Paragraph
import com.hrm.markdown.parser.ast.SetextHeading
import com.hrm.markdown.parser.ast.SoftLineBreak
import com.hrm.markdown.parser.ast.Strikethrough
import com.hrm.markdown.parser.ast.StrongEmphasis
import com.hrm.markdown.parser.ast.Table
import com.hrm.markdown.parser.ast.TableCell
import com.hrm.markdown.parser.ast.TableRow
import com.hrm.markdown.parser.ast.ThematicBreak
import com.hrm.markdown.parser.flavour.GFMFlavour
import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.parser.MarkdownNode.Block
import com.mikepenz.markdown.parser.MarkdownNode.Inline
import com.mikepenz.markdown.parser.MarkdownStream

private val flavour = GFMFlavour.copy(enableGfmAutolinks = true)

/**
 * Parses GitHub Flavored Markdown with [huarangmeng/Markdown](https://github.com/huarangmeng/Markdown).
 *
 * A stream only parses the blocks that changed. It treats unfinished markers as closed, so `**bold` is already bold. As it
 * doesn't know which chunk is the last one, this also applies to markers that are never closed.
 *
 * The parser looks up references itself, so a `ReferenceLinkHandler` can't add links that the document doesn't define.
 * Highlights such as `==text==` and formulas such as `$x$` are plain text.
 */
class HuarangmengMarkdownEngine : MarkdownEngine {
    override fun parse(content: String): MarkdownNode.Document {
        val document = MarkdownParser(flavour).parse(content)
        val converter = NodeConverter(Source(content), document.linkDefinitions.values.toList())
        return MarkdownNode.Document(0, content.length, inSourceOrder(document.children.mapNotNull(converter::block)))
    }

    override fun openStream(): MarkdownStream = object : MarkdownStream {
        private val parser = MarkdownParser(flavour).apply { beginStream() }
        private val source = Source()
        private var converter = NodeConverter(source, emptyList())
        private var nodes: List<Node> = emptyList()
        private var blocks: List<Block?> = emptyList()

        override fun append(chunk: String): MarkdownStream.Snapshot {
            source.append(chunk)
            val document = parser.append(chunk)
            val nextNodes = document.children
            val definitions = document.linkDefinitions.values.toList()
            if (definitions.map { it.destination } != converter.definitions.map { it.destination }) {
                converter = NodeConverter(source, definitions)
                nodes = emptyList()
            }
            // The parser keeps the nodes it didn't have to parse again, only the last one can still grow
            blocks = nextNodes.mapIndexed { i, node -> if (i < nodes.lastIndex && nodes[i] === node) blocks[i] else converter.block(node) }
            nodes = nextNodes
            // A later link definition can change any block
            return MarkdownStream.Snapshot(stable = emptyList(), tail = inSourceOrder(blocks.filterNotNull()))
        }
    }

    /**
     * The parser moves all link definitions to the end of the document. Those within other blocks, such as quotes, are left
     * out, as the parser has already used them and they are not shown.
     */
    private fun inSourceOrder(blocks: List<Block>): List<Block> {
        val (definitions, others) = blocks.partition { it is MarkdownNode.LinkDefinition }
        if (definitions.isEmpty()) return blocks
        return (others + definitions.filter { definition -> others.none { definition.start in it.start until it.end } }).sortedBy { it.start }
    }
}

private class Source(content: String = "") {
    val text = StringBuilder()
    private val lineStarts = mutableListOf(0)

    init {
        append(content)
    }

    fun append(chunk: String) {
        chunk.forEachIndexed { i, char -> if (char == '\n') lineStarts += text.length + i + 1 }
        text.append(chunk)
    }

    fun lineStart(line: Int) = lineStarts.getOrElse(line) { text.length }

    /** The end of [line] without its line break and the spaces before it. */
    fun lineEnd(line: Int): Int {
        var end = lineStart(line + 1)
        while (end > lineStart(line) && text[end - 1].isWhitespace()) end--
        return end
    }
}

/**
 * The parser only knows in which lines a block is. All other positions are found by going through the source along with the
 * nodes: [position] is what the next inline node starts at or after.
 */
private class NodeConverter(private val source: Source, val definitions: List<LinkReferenceDefinition>) {
    private val definitionLines = definitions.associate { it.lineRange.startLine to it.lineRange.endLine }
    private val text = source.text
    private var position = 0
    private var inlineEnd = 0

    fun block(node: Node): Block? = block(node, quotes = 0, from = 0)

    /**
     * @param quotes How many quotes [node] is in, as each line starts with their markers.
     * @param from Where the content of the parent starts. Only matters if [node] starts in the same line.
     */
    private fun block(node: Node, quotes: Int, from: Int): Block? {
        val start = start(node, quotes, from)
        val end = end(node, start)
        return when (node) {
            is Paragraph -> MarkdownNode.Paragraph(start, end, inlines(node.children, start, end))
            is Heading -> {
                var content = start
                while (content < end && text[content] == '#') content++
                MarkdownNode.Heading(start, end, node.level, inlines(node.children, content, end))
            }

            is SetextHeading -> MarkdownNode.Heading(start, end, node.level, inlines(node.children, start, end), setext = true)
            is BlockQuote -> {
                val children = node.children.mapNotNull { block(it, quotes + 1, skipSpace(start + 1)) }
                quoteOrAlert(start, children.end(end), children)
            }

            is Admonition -> admonition(node, quotes, start, end)
            is ListBlock -> {
                val items = node.children.filterIsInstance<ListItem>().map { listItem(it, quotes, from) }
                val listEnd = items.end(end)
                if (node.ordered) MarkdownNode.OrderedList(start, listEnd, node.startNumber, items) else MarkdownNode.BulletList(start, listEnd, items)
            }

            is FencedCodeBlock -> MarkdownNode.FencedCode(start, end, node.info.ifEmpty { null }, node.literal.removeSuffix("\n"))
            is IndentedCodeBlock -> MarkdownNode.IndentedCode(start, end, node.literal.removeSuffix("\n"))
            is HtmlBlock -> MarkdownNode.HtmlBlock(start, end, node.literal.removeSuffix("\n"))
            is LinkReferenceDefinition -> MarkdownNode.LinkDefinition(start, end, node.label, node.destination)
            is ThematicBreak -> MarkdownNode.HorizontalRule(start, end)
            is Table -> {
                val rows = node.children.filterIsInstance<ContainerNode>().flatMap { it.children }.filterIsInstance<TableRow>()
                val converted = rows.map { tableRow(it, quotes, from) }
                converted.firstOrNull()?.let { MarkdownNode.Table(start, end, it, converted.drop(1)) }
            }

            else -> null
        }
    }

    private fun start(node: Node, quotes: Int, from: Int): Int {
        var line = node.lineRange.startLine
        // The lines of definitions are also part of the paragraph after them
        if (node is Paragraph || node is SetextHeading) while (true) line = definitionLines[line] ?: break
        val lineStart = source.lineStart(line)
        val content = if (from > lineStart) from else skipQuotes(lineStart, quotes)
        return if (node is IndentedCodeBlock) content else skipSpaces(content)
    }

    private fun end(node: Node, start: Int): Int {
        var line = node.lineRange.endLine - 1
        while (line > node.lineRange.startLine && source.lineEnd(line) == source.lineStart(line)) line--
        return source.lineEnd(line).coerceAtLeast(start)
    }

    /** The parser can miss the last lines of a block with children. */
    private fun List<MarkdownNode>.end(own: Int) = maxOf(own, lastOrNull()?.end ?: 0)

    private fun skipSpace(from: Int) = if (text.getOrNull(from) == ' ') from + 1 else from

    private fun skipSpaces(from: Int): Int {
        var i = from
        while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
        return i
    }

    private fun skipQuotes(from: Int, quotes: Int): Int {
        var i = from
        repeat(quotes) {
            val marker = skipSpaces(i)
            if (text.getOrNull(marker) != '>') return i
            i = skipSpace(marker + 1)
        }
        return i
    }

    private fun listItem(node: ListItem, quotes: Int, from: Int): MarkdownNode.ListItem {
        val start = start(node, quotes, from)
        val end = end(node, start)
        val marker = text.substring(start, end).takeWhile { !it.isWhitespace() }
        var content = skipSpace(start + marker.length)
        if (node.taskListItem) content = skipSpaces(content) + "[x]".length
        val children = node.children.mapNotNull { block(it, quotes, content) }
        return MarkdownNode.ListItem(
            start = start,
            end = children.end(end),
            marker = marker,
            checked = if (node.taskListItem) node.checked else null,
            children = children,
        )
    }

    /**
     * An alert or a quote that starts with something similar, such as `> [!NOTE] text`. The parser removes the first line, and
     * leaves the markers of the quote in the text after it. So parse the first paragraph again, but without the markers.
     */
    private fun admonition(node: Admonition, quotes: Int, start: Int, end: Int): Block {
        val firstLine = node.lineRange.startLine
        val paragraph = (node.children.firstOrNull() as? Paragraph)?.takeIf { it.lineRange.startLine == firstLine + 1 }
        val lines = firstLine until (paragraph?.lineRange?.endLine ?: (firstLine + 1))
        fun lineStart(line: Int) = skipSpaces(if (line == firstLine) start + 1 else skipQuotes(source.lineStart(line), quotes + 1))

        // The first line makes sure that the others continue a paragraph instead of starting a list for example
        val markdown = "x\n" + lines.joinToString("") { text.substring(lineStart(it), source.lineStart(it + 1).coerceAtLeast(lineStart(it))) } +
            "\n\n" + definitions.joinToString("\n") { "[${it.label}]: <${it.destination}>" }
        val inlines = (MarkdownParser(flavour).parse(markdown).children.first() as Paragraph).children.drop(2)
        val contentStart = lineStart(firstLine)
        val contentEnd = source.lineEnd(lines.last).coerceAtLeast(contentStart)
        val first = MarkdownNode.Paragraph(contentStart, contentEnd, inlines(inlines, contentStart, contentEnd))
        val others = node.children.drop(if (paragraph == null) 0 else 1).mapNotNull { block(it, quotes + 1, skipSpace(start + 1)) }
        return quoteOrAlert(start, others.end(maxOf(end, contentEnd)), listOf(first) + others)
    }

    /** The parser only knows alerts with uppercase types that are not within other blocks. */
    private fun quoteOrAlert(start: Int, end: Int, children: List<Block>): Block {
        val inlines = (children.firstOrNull() as? MarkdownNode.Paragraph)?.children.orEmpty()
        val type = (inlines.firstOrNull() as? MarkdownNode.Text)?.takeIf { inlines.size == 1 || inlines[1] is MarkdownNode.SoftBreak }
            ?.let { MarkdownAlertType.from(it.text) }
            ?: return MarkdownNode.BlockQuote(start, end, children)
        val content = inlines.drop(2)
        val paragraph = content.firstOrNull()?.let { MarkdownNode.Paragraph(it.start, children.first().end, content) }
        return MarkdownNode.Alert(start, end, type, listOfNotNull(paragraph) + children.drop(1))
    }

    private fun tableRow(node: TableRow, quotes: Int, from: Int): MarkdownNode.TableRow {
        val start = start(node, quotes, from)
        val end = end(node, start)
        val ranges = mutableListOf<IntRange>()
        var cellStart = if (text.getOrNull(start) == '|') start + 1 else start
        var i = cellStart
        while (i < end) {
            when (text[i]) {
                '\\' -> i++
                '|' -> {
                    ranges += cellStart until i
                    cellStart = i + 1
                }
            }
            i++
        }
        if (cellStart < end) ranges += cellStart until end
        return MarkdownNode.TableRow(
            start = start,
            end = end,
            children = node.children.filterIsInstance<TableCell>().mapIndexed { index, cell ->
                // The parser adds the cells that are missing in the source
                val range = ranges.getOrNull(index) ?: (end until end)
                MarkdownNode.TableCell(range.first, range.last + 1, inlines(cell.children, range.first, range.last + 1, inTable = true))
            },
        )
    }

    private fun inlines(nodes: List<Node>, start: Int, end: Int, inTable: Boolean = false): List<Inline> {
        position = start
        inlineEnd = end
        return inlines(nodes, inTable)
    }

    private fun inlines(nodes: List<Node>, inTable: Boolean): List<Inline> {
        val result = mutableListOf<Inline>()
        fun add(inline: Inline) {
            val previous = result.lastOrNull()
            if (previous is MarkdownNode.Text && inline is MarkdownNode.Text) {
                result[result.lastIndex] = MarkdownNode.Text(previous.start, inline.end, previous.text + inline.text)
            } else {
                result += inline
            }
        }

        fun addText(written: String, value: String) {
            val start = skip(written)
            if (value.isNotEmpty()) add(MarkdownNode.Text(start, position, value))
        }

        nodes.forEach { node ->
            when (node) {
                is EscapedChar -> addText("\\${node.literal}", node.literal)
                is HtmlEntity -> addText(node.literal, node.resolved)
                is SoftLineBreak -> {
                    val start = skip("\n")
                    add(MarkdownNode.SoftBreak(start, position))
                }

                is HardLineBreak -> {
                    val start = position
                    val lineBreak = skip("\n")
                    add(MarkdownNode.HardBreak(start, lineBreak))
                }

                is InlineCode -> {
                    val start = find("`")
                    val fence = text.substring(start, inlineEnd).takeWhile { it == '`' }
                    position = start + fence.length
                    val content = position
                    // A longer sequence of backticks doesn't close this one
                    var close = find(fence)
                    while (text.getOrNull(close + fence.length) == '`' && close < inlineEnd) {
                        while (text.getOrNull(close) == '`') close++
                        position = close
                        close = find(fence)
                    }
                    position = if (close > content || text.startsWith(fence, close)) (close + fence.length).coerceAtMost(inlineEnd) else inlineEnd
                    // In tables, `\|` is the only way to write a pipe
                    add(MarkdownNode.CodeSpan(start, position, if (inTable) node.literal.replace("\\|", "|") else node.literal))
                }

                is InlineHtml -> {
                    val start = skip(node.literal)
                    add(MarkdownNode.HtmlInline(start, position, node.literal))
                }

                is Autolink -> {
                    var start = skip(node.literal)
                    val children = listOf(MarkdownNode.Text(start, position, node.literal))
                    if (start > 0 && text[start - 1] == '<') {
                        start--
                        skip(">")
                    }
                    val isAddress = node.isEmail && !node.destination.startsWith("mailto:")
                    add(MarkdownNode.Link(start, position, LinkTarget.Url(if (isAddress) "mailto:${node.destination}" else node.destination), children))
                }

                is Emphasis -> styled(node, node.delimiter.toString(), inTable, MarkdownNode::Emphasis).let(::add)
                is StrongEmphasis -> styled(node, "${node.delimiter}${node.delimiter}", inTable, MarkdownNode::Strong).let(::add)
                is Strikethrough -> {
                    val marker = if (text.startsWith("~~", find("~"))) "~~" else "~"
                    add(styled(node, marker, inTable, MarkdownNode::Strikethrough))
                }

                is Link -> if (isPlainUrl()) {
                    val url = node.children.filterIsInstance<LeafNode>().joinToString("") { it.literal }
                    val start = skip(url)
                    add(MarkdownNode.Link(start, position, LinkTarget.Url(node.destination), listOf(MarkdownNode.Text(start, position, url))))
                } else {
                    val start = skip("[")
                    val children = inlines(node.children, inTable)
                    skipLinkTarget()
                    add(MarkdownNode.Link(start, position, LinkTarget.Url(node.destination), children))
                }

                is Image -> {
                    val start = skip("![")
                    val alt = inlines(node.children, inTable).plainText().ifBlank { null }
                    skipLinkTarget()
                    add(MarkdownNode.Image(start, position, LinkTarget.Url(node.destination), alt))
                }

                is ContainerNode -> inlines(node.children, inTable).forEach(::add)
                is LeafNode -> addText(node.literal, node.literal.replace(SPACES, " "))
            }
        }
        return result
    }

    private fun styled(node: ContainerNode, marker: String, inTable: Boolean, create: (Int, Int, List<Inline>) -> Inline): Inline {
        val start = skip(marker)
        val children = inlines(node.children, inTable)
        skip(marker)
        return create(start, position, children)
    }

    /** The parser uses the same node for `http://a.b` and `[a](http://a.b)`. */
    private fun isPlainUrl(): Boolean {
        var i = position
        while (i < inlineEnd && text[i] in " \t\r\n>") i++
        return i < inlineEnd && text[i] != '['
    }

    /** Where [written] is next, or [position] if it is missing, e.g. because a stream has not finished yet. */
    private fun find(written: String): Int {
        val index = text.indexOf(written, position)
        return if (index == -1 || index + written.length > inlineEnd) position else index
    }

    /** Moves [position] after [written], and returns its start. */
    private fun skip(written: String): Int {
        val start = find(written)
        if (text.startsWith(written, start)) position = (start + written.length).coerceAtMost(inlineEnd)
        return start
    }

    /** Moves [position] after `](url "title")`, `][label]` or `]`. */
    private fun skipLinkTarget() {
        skip("]")
        when (text.getOrNull(position).takeIf { position < inlineEnd }) {
            '[' -> skip("]")
            '(' -> {
                var depth = 0
                var i = position
                while (i < inlineEnd) {
                    val char = text[i]
                    when {
                        char == '\\' -> i++
                        char == '<' && text.substring(position + 1, i).isBlank() -> i = closing('>', i)
                        (char == '"' || char == '\'') && text[i - 1].isWhitespace() -> i = closing(char, i)
                        char == '(' -> depth++
                        char == ')' -> if (--depth == 0) {
                            position = i + 1
                            return
                        }
                    }
                    i++
                }
            }
        }
    }

    private fun closing(char: Char, open: Int): Int {
        var i = open + 1
        while (i < inlineEnd && text[i] != char) i += if (text[i] == '\\') 2 else 1
        return i
    }

    private fun List<Inline>.plainText(): String = joinToString("") {
        when (it) {
            is MarkdownNode.Text -> it.text
            is MarkdownNode.CodeSpan -> it.code
            is MarkdownNode.Image -> it.alt.orEmpty()
            is MarkdownNode.SoftBreak, is MarkdownNode.HardBreak -> " "
            else -> it.children.filterIsInstance<Inline>().plainText()
        }
    }

    private companion object {
        val SPACES = Regex(" {2,}")
    }
}
