package com.mikepenz.markdown.swiftmarkdown

import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.parser.MarkdownNode.Block
import com.mikepenz.markdown.parser.MarkdownNode.Inline
import com.mikepenz.markdown.swiftmarkdown.bridge.MDRNode
import com.mikepenz.markdown.swiftmarkdown.bridge.MDRParser
import kotlinx.cinterop.ExperimentalForeignApi

/**
 * Parses GitHub Flavored Markdown with [swift-markdown](https://github.com/swiftlang/swift-markdown).
 *
 * A stream parses the whole text again for every chunk. The parser looks up references itself, so a `ReferenceLinkHandler`
 * has no effect. URLs without angle brackets, highlights such as `==text==` and formulas such as `$x$` are plain text.
 *
 * A text with thousands of style markers in one paragraph is shown as its source, see [mayOverflow].
 */
@OptIn(ExperimentalForeignApi::class)
class SwiftMarkdownEngine : MarkdownEngine {
    override fun parse(content: String): MarkdownNode.Document {
        if (mayOverflow(content)) return MarkdownNode.Document(0, content.length, listOf(plainSource(content, 0, content.length)))
        // Two more for the text in the innermost element and the document itself
        val document = MDRParser.parse(content, maxDepth = MAX_BLOCK_DEPTH + MAX_NESTING_DEPTH + 2L)
        return MarkdownNode.Document(0, content.length, NodeConverter(content).blocks(document, 0, content.length))
    }
}

/** Inline elements in more than this many others are shown as their source, as [MarkdownEngine] asks for. */
private const val MAX_NESTING_DEPTH = 50

/** Blocks in more than this many others are shown as their source. The renderer shows fewer, a list counts twice here. */
private const val MAX_BLOCK_DEPTH = 100

/**
 * Whether [text] could be nested so deeply that the parser overflows its stack, which ends the app. The parser has no limit of
 * its own, and the stack in Bridge.swift is enough for about 14,000 levels.
 *
 * Every inline element needs at least two of the counted characters in the same paragraph, so this allows 6000 levels. Every
 * block needs at least one character at the start of a line.
 *
 * shortcut: also counts elements that are not nested, such as 3000 times `**bold**` without a blank line; needs a limit in the
 * parser
 */
private fun mayOverflow(text: String): Boolean {
    var markers = 0
    text.lineSequence().forEach { line ->
        // Other whitespace, such as a non-breaking space, does not end a paragraph
        if (line.all { it == ' ' || it == '\t' }) markers = 0
        markers += line.count { it in "*_~[]" }
        if (markers > 12_000 || line.length > 1000 && line.take(1001).all { it in " \t>-+*.)" || it in '0'..'9' }) return true
    }
    return false
}

private fun plainSource(source: String, start: Int, end: Int) =
    MarkdownNode.Paragraph(start, end, listOf(MarkdownNode.Text(start, end, source.substring(start, end))))

@OptIn(ExperimentalForeignApi::class)
private class NodeConverter(private val source: String) {

    fun blocks(parent: MDRNode, start: Int, end: Int, depth: Int = 0): List<Block> {
        if (depth > MAX_BLOCK_DEPTH && start < end) {
            return listOf(plainSource(source, start, end))
        }
        return parent.mapChildren(start, end) { node, nodeStart, nodeEnd -> block(node, nodeStart, nodeEnd, depth) }.filterNotNull()
    }

    /** Keeps the positions in order and within the parent, as the parser gets some wrong and doesn't know others. */
    private fun <T> MDRNode.mapChildren(parentStart: Int, parentEnd: Int, transform: (MDRNode, start: Int, end: Int) -> T): List<T> {
        val nodes = childList
        // The start of the next node with a position, for each node
        val limits = nodes.asReversed().runningFold(parentEnd) { limit, node -> if (node.start < 0) limit else node.start.toInt().coerceAtMost(limit) }.asReversed()
        var position = parentStart
        return nodes.mapIndexed { index, node ->
            val limit = limits[index + 1].coerceAtLeast(position)
            val start = if (node.start < 0) position else node.start.toInt().coerceIn(position, limit)
            val end = if (node.start < 0) limit else node.end.toInt().coerceIn(start, limit)
            position = end
            transform(node, start, end)
        }
    }

    private fun block(node: MDRNode, start: Int, parserEnd: Int, depth: Int): Block? {
        // Some blocks end at the start of the next line. Headings with `#` end before their closing characters, but are always one line.
        val lineEnd = source.indexOfAny(charArrayOf('\n', '\r'), start).let { if (it == -1) source.length else it }
        val end = trimEnd(start, if (node.type == "Heading" && source[start] == '#') lineEnd else parserEnd)
        return when (node.type) {
            "Paragraph" -> MarkdownNode.Paragraph(start, end, inlines(node, start, end))
            "Heading" -> MarkdownNode.Heading(start, end, node.number.toInt(), inlines(node, start, end), setext = source[start] != '#')
            "BlockQuote" -> quoteOrAlert(start, end, blocks(node, start, end, depth + 1))
            "UnorderedList" -> MarkdownNode.BulletList(start, end, items(node, start, end, depth + 1))
            "OrderedList" -> MarkdownNode.OrderedList(start, end, node.number.toInt(), items(node, start, end, depth + 1))
            "CodeBlock" -> {
                val code = node.text.orEmpty().removeSuffix("\n")
                if (source[start] == '`' || source[start] == '~') {
                    MarkdownNode.FencedCode(start, end, fenceInfo(start, end), code)
                } else {
                    MarkdownNode.IndentedCode(start, end, code)
                }
            }

            "HTMLBlock" -> MarkdownNode.HtmlBlock(start, end, node.text.orEmpty().removeSuffix("\n"))
            "ThematicBreak" -> MarkdownNode.HorizontalRule(start, end)
            "Table" -> {
                val (head, body) = node.childList
                val columns = head.childList.size
                val header = tableRow(head, start, source.indexOf('\n', start).coerceIn(start, end), columns)
                MarkdownNode.Table(start, end, header, body.mapChildren(header.end, end) { row, rowStart, rowEnd -> tableRow(row, rowStart, rowEnd, columns) })
            }

            else -> null
        }
    }

    private fun trimEnd(start: Int, end: Int): Int {
        var trimmed = end
        while (trimmed > start && source[trimmed - 1].isWhitespace()) trimmed--
        return trimmed
    }

    /** The parser only returns the first word. */
    private fun fenceInfo(start: Int, end: Int) =
        source.substring(start, end).lineSequence().first().trimStart(source[start]).trim().ifEmpty { null }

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

    private fun items(node: MDRNode, start: Int, end: Int, depth: Int) = node.mapChildren(start, end) { item, itemStart, parserEnd ->
        val itemEnd = trimEnd(itemStart, parserEnd)
        MarkdownNode.ListItem(
            start = itemStart,
            end = itemEnd,
            marker = source.substring(itemStart, itemEnd).takeWhile { !it.isWhitespace() },
            checked = item.number.takeIf { it >= 0 }?.let { it == 1L },
            children = blocks(item, itemStart, itemEnd, depth + 1),
        )
    }

    private fun tableRow(node: MDRNode, start: Int, end: Int, columns: Int): MarkdownNode.TableRow {
        // Cells that are missing in the source have no position
        val cells = node.mapChildren(start, end) { cell, cellStart, cellEnd ->
            if (cell.start < 0) MarkdownNode.TableCell(end, end, emptyList()) else MarkdownNode.TableCell(cellStart, cellEnd, inlines(cell, cellStart, cellEnd))
        }
        return MarkdownNode.TableRow(start, end, cells.take(columns) + List((columns - cells.size).coerceAtLeast(0)) { MarkdownNode.TableCell(end, end, emptyList()) })
    }

    /** @param depth In how many inline elements the content of [parent] is. */
    private fun inlines(parent: MDRNode, parentStart: Int, parentEnd: Int, depth: Int = 0): List<Inline> {
        val nodes = parent.childList
        if (depth > MAX_NESTING_DEPTH && nodes.isNotEmpty()) {
            val ranges = parent.mapChildren(parentStart, parentEnd) { _, start, end -> start to end }
            val start = ranges.first().first
            val end = ranges.last().second
            return listOf(MarkdownNode.Text(start, end, source.substring(start, end)))
        }
        var index = 0
        return parent.mapChildren(parentStart, parentEnd) { node, start, end ->
            val isBeforeBreak = nodes.getOrNull(++index)?.type.let { it == "SoftBreak" || it == "LineBreak" }
            inline(node, start, end, isBeforeBreak, depth + 1)
        }.flatten()
    }

    private fun inline(node: MDRNode, start: Int, end: Int, isBeforeBreak: Boolean, depth: Int): List<Inline> = when (node.type) {
        "Text" -> {
            val text = node.text.orEmpty().replace('\n', ' ').replace(SPACES, " ")
            if (text.isEmpty()) emptyList() else listOf(MarkdownNode.Text(start, if (isBeforeBreak) trimEnd(start, end) else end, text))
        }

        "SoftBreak" -> lineBreak(start, end).let { listOf(MarkdownNode.SoftBreak(it, (it + 1).coerceAtMost(end))) }
        "LineBreak" -> {
            val lineBreak = lineBreak(start, end)
            val first = if (lineBreak > 0 && source[lineBreak - 1] == '\\') lineBreak - 1 else trimEnd(0, lineBreak)
            listOf(MarkdownNode.HardBreak(first, lineBreak))
        }

        "Emphasis" -> listOf(MarkdownNode.Emphasis(start, end, inlines(node, start, end, depth)))
        "Strong" -> listOf(MarkdownNode.Strong(start, end, inlines(node, start, end, depth)))
        "Strikethrough" ->
            if (source.startsWith("~~", start)) {
                listOf(MarkdownNode.Strikethrough(start, end, inlines(node, start, end, depth)))
            } else {
                // The other engines need two characters
                val contentStart = (start + 1).coerceAtMost(end)
                val contentEnd = (end - 1).coerceAtLeast(contentStart)
                source(start, contentStart) + inlines(node, contentStart, contentEnd, depth) + source(contentEnd, end)
            }

        "InlineCode" -> listOf(MarkdownNode.CodeSpan(start, end, node.text.orEmpty()))
        "InlineHTML" -> listOf(MarkdownNode.HtmlInline(start, end, node.text.orEmpty()))
        "Link" -> listOf(MarkdownNode.Link(start, end, LinkTarget.Url(node.text.orEmpty()), inlines(node, start, end, depth)))
        "Image" -> listOf(MarkdownNode.Image(start, end, LinkTarget.Url(node.text.orEmpty()), plainText(node).ifBlank { null }))
        // An extension of the parser: `^[text](attributes)`
        else -> source(start, end)
    }

    private fun source(start: Int, end: Int) = listOf(MarkdownNode.Text(start, end, source.substring(start, end)))

    private fun lineBreak(start: Int, end: Int) = source.indexOf('\n', start).let { if (it in start..<end) it else end }

    private fun plainText(node: MDRNode): String = when (node.type) {
        "Text", "InlineCode" -> node.text.orEmpty()
        "SoftBreak", "LineBreak" -> " "
        else -> node.childList.joinToString("", transform = ::plainText)
    }

    @Suppress("UNCHECKED_CAST")
    private val MDRNode.childList: List<MDRNode>
        get() = children as List<MDRNode>

    private companion object {
        val SPACES = Regex(" {2,}")
    }
}
