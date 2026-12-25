package com.mikepenz.markdown.parser

import androidx.compose.runtime.Immutable
import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.model.ReferenceLinkHandler

/**
 * A parsed piece of markdown, independent of the parser that produced it.
 *
 * Nodes hold content, not syntax: markers such as `**` or `> ` are left out, and escapes and entities are resolved.
 * Whatever else is needed can be read from the source text between [start] and [end].
 *
 * Nodes are compared by value, so an unchanged block that was parsed again doesn't have to be rendered again.
 */
@Immutable
sealed interface MarkdownNode {
    /** Offset of the first character in the source text, including markers. */
    val start: Int

    /**
     * Offset after the last character in the source text, including markers but not the line break that follows.
     * The renderer counts the line breaks between two blocks to space them.
     */
    val end: Int

    val children: List<MarkdownNode>
        get() = emptyList()

    /** A node that takes up its own lines. */
    @Immutable
    sealed interface Block : MarkdownNode

    /** A node within a line of text. */
    @Immutable
    sealed interface Inline : MarkdownNode

    /**
     * For blocks this library doesn't know. Rendered by `MarkdownComponents.custom`, or else through its [children].
     */
    @Immutable
    interface CustomBlock : Block {
        /** A copy with [offset] added to all positions, including those of its [children]. */
        fun movedBy(offset: Int): CustomBlock
    }

    /**
     * For inline syntax this library doesn't know. Rendered by the `MarkdownAnnotator`, or else through its [children].
     */
    @Immutable
    interface CustomInline : Inline {
        /** A copy with [offset] added to all positions, including those of its [children]. */
        fun movedBy(offset: Int): CustomInline
    }

    @Immutable
    data class Document(
        override val start: Int,
        override val end: Int,
        override val children: List<Block>,
    ) : MarkdownNode

    // Blocks

    @Immutable
    data class Paragraph(
        override val start: Int,
        override val end: Int,
        override val children: List<Inline>,
    ) : Block

    /**
     * @param level 1 to 6
     * @param setext Whether the heading is underlined with `===` or `---` instead of starting with `#`.
     */
    @Immutable
    data class Heading(
        override val start: Int,
        override val end: Int,
        val level: Int,
        override val children: List<Inline>,
        val setext: Boolean = false,
    ) : Block

    @Immutable
    data class BlockQuote(
        override val start: Int,
        override val end: Int,
        override val children: List<Block>,
    ) : Block

    /** A GitHub alert such as `> [!NOTE]`. The title line is not part of [children]. */
    @Immutable
    data class Alert(
        override val start: Int,
        override val end: Int,
        val type: MarkdownAlertType,
        override val children: List<Block>,
    ) : Block

    /** A [BulletList] or an [OrderedList]. */
    @Immutable
    sealed interface ListBlock : Block {
        override val children: List<ListItem>
    }

    @Immutable
    data class BulletList(
        override val start: Int,
        override val end: Int,
        override val children: List<ListItem>,
    ) : ListBlock

    /** @param firstNumber The number of the first item, the numbers of all others are ignored. */
    @Immutable
    data class OrderedList(
        override val start: Int,
        override val end: Int,
        val firstNumber: Int,
        override val children: List<ListItem>,
    ) : ListBlock

    /**
     * @param marker The marker as written, without spaces, e.g. `-` or `3)`.
     * @param checked The state of the checkbox, or `null` if this isn't a task.
     */
    @Immutable
    data class ListItem(
        override val start: Int,
        override val end: Int,
        val marker: String,
        val checked: Boolean?,
        override val children: List<Block>,
    ) : MarkdownNode

    /**
     * @param info The text after the opening fence, e.g. `kotlin`, or `null` if there is none.
     * @param code The lines between the fences, without a trailing line break.
     */
    @Immutable
    data class FencedCode(
        override val start: Int,
        override val end: Int,
        val info: String?,
        val code: String,
    ) : Block

    /** @param code The lines without the indentation that marks them as code, and without a trailing line break. */
    @Immutable
    data class IndentedCode(
        override val start: Int,
        override val end: Int,
        val code: String,
    ) : Block

    /** @param rows Each with as many cells as the [header]. */
    @Immutable
    data class Table(
        override val start: Int,
        override val end: Int,
        val header: TableRow,
        val rows: List<TableRow>,
    ) : Block {
        override val children: List<TableRow>
            get() = listOf(header) + rows
    }

    @Immutable
    data class TableRow(
        override val start: Int,
        override val end: Int,
        override val children: List<TableCell>,
    ) : MarkdownNode

    @Immutable
    data class TableCell(
        override val start: Int,
        override val end: Int,
        override val children: List<Inline>,
    ) : MarkdownNode

    @Immutable
    data class HorizontalRule(
        override val start: Int,
        override val end: Int,
    ) : Block

    /** Not rendered by default. */
    @Immutable
    data class HtmlBlock(
        override val start: Int,
        override val end: Int,
        val html: String,
    ) : Block

    /** `[label]: destination`, not rendered. The [label] has no brackets. */
    @Immutable
    data class LinkDefinition(
        override val start: Int,
        override val end: Int,
        val label: String,
        val destination: String,
    ) : Block

    // Inlines

    /**
     * Neighboring texts should be merged into one node.
     *
     * @param text Without spaces at the start of a line, or at the start and end of a paragraph, heading or table cell.
     *   Several spaces in a row are one space.
     */
    @Immutable
    data class Text(
        override val start: Int,
        override val end: Int,
        val text: String,
    ) : Inline

    /** A line break in the source that is usually rendered as a space. */
    @Immutable
    data class SoftBreak(
        override val start: Int,
        override val end: Int,
    ) : Inline

    /** A line break that is always rendered as one. */
    @Immutable
    data class HardBreak(
        override val start: Int,
        override val end: Int,
    ) : Inline

    @Immutable
    data class Emphasis(
        override val start: Int,
        override val end: Int,
        override val children: List<Inline>,
    ) : Inline

    @Immutable
    data class Strong(
        override val start: Int,
        override val end: Int,
        override val children: List<Inline>,
    ) : Inline

    @Immutable
    data class Strikethrough(
        override val start: Int,
        override val end: Int,
        override val children: List<Inline>,
    ) : Inline

    @Immutable
    data class Highlight(
        override val start: Int,
        override val end: Int,
        override val children: List<Inline>,
    ) : Inline

    /** @param code The literal text. Line breaks in it are shown as spaces, unless `eolAsNewLine` is set. */
    @Immutable
    data class CodeSpan(
        override val start: Int,
        override val end: Int,
        val code: String,
    ) : Inline

    /**
     * Any kind of link, including plain URLs and email addresses.
     *
     * Only a [LinkTarget.Reference] can contain other links, which are used when the reference is not defined.
     */
    @Immutable
    data class Link(
        override val start: Int,
        override val end: Int,
        val target: LinkTarget,
        override val children: List<Inline>,
    ) : Inline

    /** @param alt The alternative text without formatting, or `null` if there is none. */
    @Immutable
    data class Image(
        override val start: Int,
        override val end: Int,
        val target: LinkTarget,
        val alt: String?,
    ) : Inline

    /**
     * Rendered as written in the source.
     *
     * @param formula The text between the delimiters, e.g. `$` or `$$`.
     * @param display Whether the formula is meant to stand on its own line (`$$`).
     */
    @Immutable
    data class Math(
        override val start: Int,
        override val end: Int,
        val formula: String,
        val display: Boolean,
    ) : Inline

    /** A single tag such as `<b>`, not rendered by default. */
    @Immutable
    data class HtmlInline(
        override val start: Int,
        override val end: Int,
        val html: String,
    ) : Inline
}

/** Where a link or image points to. */
@Immutable
sealed interface LinkTarget {
    /** The address, or `null` if there is none or [referenceLinkHandler] doesn't know it. */
    fun resolve(referenceLinkHandler: ReferenceLinkHandler?): String? = when (this) {
        is Url -> destination
        // Handlers expect labels with their brackets
        is Reference -> referenceLinkHandler?.find("[$label]")
    }?.takeIf { it.isNotEmpty() }

    /** @param destination The address, with `mailto:` for email addresses. */
    @Immutable
    data class Url(val destination: String) : LinkTarget

    /**
     * A reference such as `[label]`, for the `ReferenceLinkHandler` to look up. The [label] has no brackets, and keeps its
     * entities.
     *
     * Engines should not look references up themselves, as the handler may know labels the document doesn't define. If a
     * parser always does, use a [Url] for those it found, and [MarkdownNode.Text] for all others.
     */
    @Immutable
    data class Reference(val label: String) : LinkTarget
}

/** A copy of this node with [offset] added to its positions and those of its children. */
@Suppress("UNCHECKED_CAST") // every branch returns the type of its node
fun <N : MarkdownNode> N.movedBy(offset: Int): N {
    fun <C : MarkdownNode> List<C>.moved() = map { it.movedBy(offset) }
    val start = start + offset
    val end = end + offset
    return when (val node: MarkdownNode = this) {
        is MarkdownNode.Document -> node.copy(start, end, node.children.moved())
        is MarkdownNode.Paragraph -> node.copy(start, end, node.children.moved())
        is MarkdownNode.Heading -> node.copy(start, end, children = node.children.moved())
        is MarkdownNode.BlockQuote -> node.copy(start, end, node.children.moved())
        is MarkdownNode.Alert -> node.copy(start, end, children = node.children.moved())
        is MarkdownNode.BulletList -> node.copy(start, end, node.children.moved())
        is MarkdownNode.OrderedList -> node.copy(start, end, children = node.children.moved())
        is MarkdownNode.ListItem -> node.copy(start, end, children = node.children.moved())
        is MarkdownNode.FencedCode -> node.copy(start, end)
        is MarkdownNode.IndentedCode -> node.copy(start, end)
        is MarkdownNode.Table -> node.copy(start, end, node.header.movedBy(offset), node.rows.moved())
        is MarkdownNode.TableRow -> node.copy(start, end, node.children.moved())
        is MarkdownNode.TableCell -> node.copy(start, end, node.children.moved())
        is MarkdownNode.HorizontalRule -> node.copy(start, end)
        is MarkdownNode.HtmlBlock -> node.copy(start, end)
        is MarkdownNode.LinkDefinition -> node.copy(start, end)
        is MarkdownNode.CustomBlock -> node.movedBy(offset)
        is MarkdownNode.Text -> node.copy(start, end)
        is MarkdownNode.SoftBreak -> node.copy(start, end)
        is MarkdownNode.HardBreak -> node.copy(start, end)
        is MarkdownNode.Emphasis -> node.copy(start, end, node.children.moved())
        is MarkdownNode.Strong -> node.copy(start, end, node.children.moved())
        is MarkdownNode.Strikethrough -> node.copy(start, end, node.children.moved())
        is MarkdownNode.Highlight -> node.copy(start, end, node.children.moved())
        is MarkdownNode.CodeSpan -> node.copy(start, end)
        is MarkdownNode.Link -> node.copy(start, end, children = node.children.moved())
        is MarkdownNode.Image -> node.copy(start, end)
        is MarkdownNode.Math -> node.copy(start, end)
        is MarkdownNode.HtmlInline -> node.copy(start, end)
        is MarkdownNode.CustomInline -> node.movedBy(offset)
    } as N
}
