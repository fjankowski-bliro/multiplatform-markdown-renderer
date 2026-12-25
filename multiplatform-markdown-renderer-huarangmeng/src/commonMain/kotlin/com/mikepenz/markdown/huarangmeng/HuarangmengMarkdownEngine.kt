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

// Plain URLs are found by NodeConverter, as the parser would break `[http://a.b](http://a.b)` and `**http://a.b**`
private val flavour = GFMFlavour

/** Texts with inline elements nested deeper than this are shown as their source, as [MarkdownEngine] asks for. */
private const val MAX_NESTING_DEPTH = 50

/**
 * Parses GitHub Flavored Markdown with [huarangmeng/Markdown](https://github.com/huarangmeng/Markdown).
 *
 * A stream only parses the blocks that changed. It treats unfinished markers as closed, so `**bold` is already bold. As it
 * doesn't know which chunk is the last one, this also applies to markers that are never closed.
 *
 * The parser looks up references itself, so a `ReferenceLinkHandler` can't add links that the document doesn't define.
 * Highlights such as `==text==` and formulas such as `$x$` are plain text.
 *
 * A text with hundreds of style markers that may be nested is shown as its source, see [mayOverflow].
 */
class HuarangmengMarkdownEngine : MarkdownEngine {
    override fun parse(content: String): MarkdownNode.Document {
        if (mayOverflow(content)) return MarkdownNode.Document(0, content.length, listOf(plainSource(content)))
        val document = MarkdownParser(flavour).parse(content)
        val converter = NodeConverter(Source(content), document.linkDefinitions.values.toList())
        return MarkdownNode.Document(0, content.length, inSourceOrder(document.children.mapNotNull(converter::block)))
    }

    override fun openStream(): MarkdownStream = object : MarkdownStream {
        private val parser = MarkdownParser(flavour).apply { beginStream() }
        private val source = Source()
        private var converter = NodeConverter(source, emptyList(), isStream = true)
        private var nodes: List<Node> = emptyList()
        private var blocks: List<Block?> = emptyList()
        private var isPlain = false

        override fun append(chunk: String): MarkdownStream.Snapshot {
            // Only the last paragraph can still get more markers
            val from = source.text.lastIndexOf("\n\n").coerceAtLeast(0)
            source.append(chunk)
            isPlain = isPlain || mayOverflow(source.text, from)
            if (isPlain) return MarkdownStream.Snapshot(stable = emptyList(), tail = listOf(plainSource(source.text.toString())))
            val document = parser.append(chunk)
            val nextNodes = document.children
            val definitions = document.linkDefinitions.values.toList()
            if (definitions.map { it.destination } != converter.definitions.map { it.destination }) {
                converter = NodeConverter(source, definitions, isStream = true)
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

/**
 * Whether [text] could have so many nested inline elements that the parser overflows the stack, which can't be caught on iOS. It
 * has no limit of its own and fails between 700 and 1000 levels there.
 *
 * Counts the markers in each paragraph, without those of simple elements such as `**bold**`, as they are never nested.
 *
 * shortcut: also counts markers in code, so 500 lines such as `char *a;` without a blank line are plain text; needs a limit in
 * the parser
 */
private fun mayOverflow(text: CharSequence, from: Int = 0): Boolean {
    var markers = 0
    var opener: String? = null
    var isBlankLine = false
    var i = from
    while (i < text.length) {
        val char = text[i]
        val start = i++
        if (char != '\n' && char !in " \t\r") isBlankLine = false
        when (char) {
            '\n' -> {
                if (isBlankLine) {
                    markers = 0
                    opener = null
                }
                isBlankLine = true
            }

            '*', '_', '~' -> {
                while (i < text.length && text[i] == char) i++
                val before = text.getOrNull(start - 1) ?: ' '
                val after = text.getOrNull(i) ?: ' '
                if (before.isWhitespace() && after.isWhitespace()) continue
                if (char == '_' && before.isLetterOrDigit() && after.isLetterOrDigit()) continue
                val marker = text.substring(start, i)
                // `***a***` is two elements
                val elements = (marker.length + 1) / 2
                if (marker == opener && !before.isWhitespace()) {
                    markers -= elements
                    opener = null
                } else {
                    markers += elements
                    opener = marker.takeIf { !before.isLetterOrDigit() && before != '\\' && after.isLetterOrDigit() }
                }
            }

            '!' -> if (text.getOrNull(i) == '[') markers++
            // What follows may not be a marker, so it can't close the element
            '\\', '`', '<', '[', ']' -> opener = null
        }
        if (markers > 500) return true
    }
    return false
}

private fun plainSource(content: String) =
    MarkdownNode.Paragraph(0, content.length, listOf(MarkdownNode.Text(0, content.length, content)))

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
private class NodeConverter(
    private val source: Source,
    val definitions: List<LinkReferenceDefinition>,
    private val isStream: Boolean = false,
) {
    private val definitionLines = definitions.associate { it.lineRange.startLine to it.lineRange.endLine }
    private val text = source.text
    private var position = 0
    private var inlineEnd = 0
    private var inLink = false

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
        fun lineStart(line: Int) = skipSpaces(if (line == firstLine) start + 1 else skipQuotes(source.lineStart(line), quotes + 1))

        // The first line makes sure that the others continue a paragraph instead of starting a list for example
        fun parse(endLine: Int): List<Node>? {
            val lines = (firstLine until endLine).joinToString("") { text.substring(lineStart(it), source.lineStart(it + 1).coerceAtLeast(lineStart(it))) }
            val markdown = "x\n$lines\n\n" + definitions.joinToString("\n") { "[${it.label}]: <${it.destination}>" }
            return (MarkdownParser(flavour).parse(markdown).children.first() as? Paragraph)?.children?.drop(2)
        }

        val paragraphEnd = (node.children.firstOrNull() as? Paragraph)?.lineRange?.takeIf { it.startLine == firstLine + 1 }?.endLine
        // The lines together can also be a heading or a table, then only the first line is parsed again
        val paragraph = paragraphEnd?.let(::parse)
        val contentStart = lineStart(firstLine)
        val contentEnd = source.lineEnd(if (paragraph == null) firstLine else paragraphEnd - 1).coerceAtLeast(contentStart)
        val inlines = paragraph ?: parse(firstLine + 1).orEmpty()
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
        // Checked without recursion, which could overflow the stack before it gets to the limit. The last level is only text.
        val levels = generateSequence(nodes) { level -> level.flatMap { (it as? ContainerNode)?.children.orEmpty() }.ifEmpty { null } }
        if (levels.drop(MAX_NESTING_DEPTH + 1).any()) return listOf(MarkdownNode.Text(start, end, text.substring(start, end)))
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
                    val fence = backticks(start)
                    // Only a sequence of backticks with the same length closes this one
                    var close = start + fence
                    while (close < inlineEnd && backticks(close) != fence) close += backticks(close) + 1
                    position = (close + fence).coerceAtMost(inlineEnd)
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

                is Link -> {
                    val start = skip("[")
                    val children = linkText(node.children, inTable)
                    skipLinkTarget()
                    add(MarkdownNode.Link(start, position, LinkTarget.Url(node.destination), children))
                }

                is Image -> {
                    val start = skip("![")
                    val alt = linkText(node.children, inTable).plainText().ifBlank { null }
                    skipLinkTarget()
                    add(MarkdownNode.Image(start, position, LinkTarget.Url(node.destination), alt))
                }

                is ContainerNode -> inlines(node.children, inTable).forEach(::add)
                is LeafNode -> {
                    val literal = if (isStream) withoutAddedMarkers(node.literal) else node.literal
                    addText(literal, literal.replace(SPACES, " "))
                }
            }
        }
        return if (inLink) result else result.flatMap { if (it is MarkdownNode.Text) linkUrls(it) else listOf(it) }
    }

    /** Turns plain URLs in [node] into links. */
    private fun linkUrls(node: MarkdownNode.Text): List<Inline> {
        val result = mutableListOf<Inline>()
        var from = 0
        var start = node.start
        for (match in URL.findAll(node.text)) {
            if (match.range.first > 0 && node.text[match.range.first - 1].let { !it.isWhitespace() && it !in "*_~(" }) continue
            var url = match.value.trimEnd(*URL_END)
            while (url.endsWith(')') && url.count { it == ')' } > url.count { it == '(' }) url = url.dropLast(1).trimEnd(*URL_END)
            if (!URL.matches(url)) continue
            val urlStart = text.indexOf(url, start)
            // The source is different if the URL contains entities or escapes
            if (urlStart == -1 || urlStart + url.length > node.end) continue
            if (match.range.first > from) result += MarkdownNode.Text(start, urlStart, node.text.substring(from, match.range.first))
            start = urlStart + url.length
            from = match.range.first + url.length
            val destination = if (url.startsWith("www.", ignoreCase = true)) "http://$url" else url
            result += MarkdownNode.Link(urlStart, start, LinkTarget.Url(destination), listOf(MarkdownNode.Text(urlStart, start, url)))
        }
        if (from < node.text.length) result += MarkdownNode.Text(start, node.end, node.text.substring(from))
        return result
    }

    private fun linkText(nodes: List<Node>, inTable: Boolean): List<Inline> {
        val wasInLink = inLink
        inLink = true
        return inlines(nodes, inTable).also { inLink = wasInLink }
    }

    private fun styled(node: ContainerNode, marker: String, inTable: Boolean, create: (Int, Int, List<Inline>) -> Inline): Inline {
        val start = skip(marker)
        val children = inlines(node.children, inTable)
        skip(marker)
        return create(start, position, children)
    }

    /** The parser closes `**a` by adding `**`. Without this, that would also turn `$5` into `$5$` and `a == b` into `a == b==`. */
    private fun withoutAddedMarkers(literal: String): String {
        val shortest = literal.trimEnd(*ADDED_MARKERS).length
        return (literal.length downTo shortest).map(literal::take).firstOrNull { text.startsWith(it, find(it)) } ?: literal
    }

    private fun backticks(from: Int): Int {
        var end = from
        while (end < inlineEnd && text[end] == '`') end++
        return end - from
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
        val ADDED_MARKERS = "*_~=+^$`])".toCharArray()
        val URL = Regex("(?:https?://|www\\.)[^\\s<]+", RegexOption.IGNORE_CASE)
        val URL_END = "?!.,:;*_~'\"".toCharArray()
    }
}
