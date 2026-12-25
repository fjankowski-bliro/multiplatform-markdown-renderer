package com.mikepenz.markdown.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.model.MarkdownColors
import com.mikepenz.markdown.model.MarkdownTypography
import com.mikepenz.markdown.model.ReferenceLinkHandler
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.CompositeASTNode
import org.intellij.markdown.ast.LeafASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

/**
 * Tag used to indicate an image url for inline content. Required for rendering.
 */
const val MARKDOWN_TAG_IMAGE_URL = "MARKDOWN_IMAGE_URL"

/**
 * Resolve the alt text for an `IMAGE` node — used as the contents of the
 * web-style hover tooltip. Falls back through `LINK_TEXT` (inline + full
 * reference forms) and `LINK_LABEL` (short reference form).
 */
fun ASTNode.resolveImageAlt(content: String): String? {
    // entities are not decoded in code, so alt text with a code span is left as it is
    fun ASTNode.altText() = if (findChildOfTypeRecursive(MarkdownElementTypes.CODE_SPAN) == null) {
        getDecodedTextInNode(content)
    } else {
        getUnescapedTextInNode(content)
    }.trim('[', ']').trim()

    findChildOfTypeRecursive(MarkdownElementTypes.LINK_TEXT)?.let {
        val text = it.altText()
        if (text.isNotEmpty()) return text
    }
    findChildOfTypeRecursive(MarkdownElementTypes.LINK_LABEL)?.let {
        val text = it.altText()
        if (text.isNotEmpty()) return text
    }
    return null
}

/**
 * Resolve the destination URL for an `IMAGE` node. Falls back to looking up
 * a `FULL_REFERENCE_LINK` / `SHORT_REFERENCE_LINK` descendant's `LINK_LABEL`
 * via the supplied [referenceLinkHandler] when no inline `LINK_DESTINATION`
 * is present (i.e. for reference-style images like `![alt][id]`).
 */
fun ASTNode.resolveImageLink(
    content: String,
    referenceLinkHandler: ReferenceLinkHandler?,
): String? {
    // the image's own destination first: `<url>` is not a LINK_DESTINATION, and the alt text may hold a link
    // an empty one (`<>`) is no image: inline content with an empty alternate text throws
    findChildOfType(MarkdownElementTypes.INLINE_LINK)?.findLinkDestination(content)?.let { return it.takeIf(String::isNotEmpty) }
    findChildOfTypeRecursive(MarkdownElementTypes.LINK_DESTINATION)?.let {
        return it.getDestinationText(content).takeIf(String::isNotEmpty)
    }
    val refNode = findChildOfTypeRecursive(MarkdownElementTypes.FULL_REFERENCE_LINK)
        ?: findChildOfTypeRecursive(MarkdownElementTypes.SHORT_REFERENCE_LINK)
        ?: return null
    val label = refNode.findChildOfType(MarkdownElementTypes.LINK_LABEL)
        ?.getUnescapedTextInNode(content)
        ?: return null
    return referenceLinkHandler?.find(label)?.takeIf { it.isNotEmpty() }
}

/**
 * Resolve the [MarkdownAlertType] of a `GFMElementTypes.ALERT` node from its `ALERT_TITLE` token,
 * e.g. `[!NOTE]`. Returns `null` when the node carries no recognisable marker.
 */
fun ASTNode.findAlertType(content: String): MarkdownAlertType? =
    findChildOfType(GFMTokenTypes.ALERT_TITLE)?.let { MarkdownAlertType.from(it.getTextInNode(content).toString()) }

/**
 * How deeply elements may nest before the rest is shown as its plain source: the input is untrusted, and rendering
 * recurses once or more per level.
 * shortcut: fixed for blocks and inline elements alike, make it configurable if real documents need more.
 */
internal const val MAX_NESTING_DEPTH = 50

/**
 * The parser's time and memory grow steeply with the container nesting depth, which the container prefix of a line
 * bounds. Content with a longer prefix must never reach the parser: a few KB then keep it busy for tens of seconds or
 * exhaust the heap for all threads. The limit leaves room for the [MAX_NESTING_DEPTH] levels which are rendered.
 * shortcut: bounds the depth only, parse time still grows with the number of deeply nested or following blank lines.
 * Add a time or size budget if that is too slow.
 */
internal const val MAX_CONTAINER_PREFIX_LENGTH = 200

// "[", "]", "x" and "X" are task list boxes: "- [x] - [x] " nests like "- - " does
private const val CONTAINER_PREFIX_CHARS = " \t>-*+.)0123456789[]xX"

/**
 * Follows the container prefix of each line through [text], which continues a line whose prefix is [prefix]
 * columns long so far, or -1 if it already ended. Returns the same for the end of [text], or `null` once a prefix
 * is longer than [MAX_CONTAINER_PREFIX_LENGTH].
 */
internal fun scanContainerPrefix(text: CharSequence, prefix: Int = 0): Int? {
    var length = prefix
    for (char in text) {
        length = when {
            char == '\n' -> 0
            // a tab is up to 4 columns, counting it as one would let tab indented lines nest 4 times as deep
            length >= 0 && char in CONTAINER_PREFIX_CHARS -> length + if (char == '\t') 4 else 1
            else -> -1
        }
        if (length > MAX_CONTAINER_PREFIX_LENGTH) return null
    }
    return length
}

/** A leaf whose source text is shown as it is. Not a parser type, so no annotator takes it for its own. */
internal val PLAIN_SOURCE: IElementType = MarkdownElementType("PLAIN_SOURCE")

/** A paragraph showing the first [length] characters of the content as they are, for content which is not parsed. */
internal fun plainSourceNode(length: Int): ASTNode =
    CompositeASTNode(MarkdownElementTypes.PARAGRAPH, listOf(LeafASTNode(PLAIN_SOURCE, 0, length)))

private val nestingInlineTypes = setOf(
    MarkdownElementTypes.EMPH,
    MarkdownElementTypes.STRONG,
    MarkdownElementTypes.INLINE_LINK,
    MarkdownElementTypes.FULL_REFERENCE_LINK,
    MarkdownElementTypes.SHORT_REFERENCE_LINK,
    GFMElementTypes.STRIKETHROUGH,
    GFMElementTypes.HIGHLIGHT,
)

/** Whether the content of this node is past [MAX_NESTING_DEPTH] levels of inline elements. */
internal fun ASTNode.isNestedTooDeep(): Boolean =
    generateSequence(this) { it.parent }.filter { it.type in nestingInlineTypes }.drop(MAX_NESTING_DEPTH).any()

/** This node and its descendants in source order. Uses a stack, not recursion, as input may nest arbitrarily deep. */
internal fun ASTNode.preOrder(descend: (ASTNode) -> Boolean = { true }): Sequence<ASTNode> = sequence {
    val pending = ArrayDeque(listOf(this@preOrder))
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        yield(node)
        if (descend(node)) pending.addAll(node.children.asReversed())
    }
}

/**
 * Find a descendant node
 */
internal fun ASTNode.findChildOfTypeRecursive(type: IElementType): ASTNode? =
    preOrder().drop(1).firstOrNull { it.type == type }

/**
 * Helper function to drop the first and last element in the children list.
 * E.g., we don't want to render the brackets of a link
 */
internal fun List<ASTNode>.innerList(): List<ASTNode> = this.subList(1, this.size - 1)

/**
 * Extension function for `ASTNode` that retrieves the unescaped text within the node.
 *
 * This function first gets the text within the node, then converts it to a string.
 * It then uses `EntityConverter.replaceEntities` to replace any escaped entities
 * in the text, ensuring that the text is properly unescaped.
 *
 * @param allFileText The complete text of the file, which is used to extract the text within the node.
 * @return The unescaped text within the node.
 */
fun ASTNode.getUnescapedTextInNode(allFileText: CharSequence): String {
    val escapedText = getTextInNode(allFileText).toString()
    return EntityConverter.replaceEntities(
        escapedText,
        processEntities = false,
        processEscapes = true
    )
}

/** [getUnescapedTextInNode] which also decodes HTML entities, for shown text and destinations. Not for code. */
internal fun ASTNode.getDecodedTextInNode(allFileText: CharSequence): String =
    EntityConverter.replaceEntities(getTextInNode(allFileText), processEntities = true, processEscapes = true)

/** The destination of an inline link or a link definition, without the angle brackets of `<url>`. */
internal fun ASTNode.findLinkDestination(content: CharSequence): String? =
    (findChildOfType(MarkdownElementTypes.LINK_DESTINATION) ?: findChildOfType(MarkdownElementTypes.AUTOLINK))
        ?.getDestinationText(content)

private fun ASTNode.getDestinationText(content: CharSequence): String = EntityConverter.replaceEntities(
    getTextInNode(content).toString().removeSurrounding("<", ">"),
    processEntities = true,
    processEscapes = true,
)

/**
 * Extension function to map auto-link nodes to a specified target type.
 *
 * This function iterates over a list of `ASTNode` objects and replaces
 * `GFM_AUTOLINK`, `AUTOLINK`, and `EMAIL_AUTOLINK` nodes with a new `LeafASTNode`
 * of the specified target type. Other nodes remain unchanged.
 *
 * @param targetType The target type to map auto-link nodes to. Defaults to `MarkdownTokenTypes.TEXT`.
 * @return A new list of `ASTNode` objects with auto-link nodes mapped to the target type.
 */
fun List<ASTNode>.mapAutoLinkToType(targetType: IElementType = MarkdownTokenTypes.TEXT): List<ASTNode> {
    // bottom up without recursion: in reverse source order, the children of a node are on top of the stack
    val mapped = ArrayDeque<ASTNode>()
    flatMap { node -> node.preOrder { it is CompositeASTNode }.toList() }.asReversed().forEach {
        mapped.addLast(
            if (it is LeafASTNode) {
                if (
                    it.type == GFMTokenTypes.GFM_AUTOLINK ||
                    it.type == MarkdownElementTypes.AUTOLINK ||
                    it.type == MarkdownTokenTypes.EMAIL_AUTOLINK
                ) {
                    LeafASTNode(targetType, it.startOffset, it.endOffset)
                } else {
                    it
                }
            } else if (it is CompositeASTNode) {
                CompositeASTNode(it.type, List(it.children.size) { mapped.removeLast() })
            } else {
                it
            }
        )
    }
    return mapped.asReversed().toList()
}

/**
 * Helper function to lookup link definitions in the parsed markdown tree.
 */
internal fun lookupLinkDefinition(
    store: MutableMap<String, String?>,
    root: ASTNode,
    content: CharSequence,
    recursive: Boolean = true,
    onlyDefinitions: Boolean = false,
) {
    val nodes = if (recursive) root.preOrder() else sequenceOf(root)
    nodes.forEach { node ->
        var linkOnly = false
        val linkLabel = if (node.type == MarkdownElementTypes.LINK_DEFINITION) {
            node.findChildOfType(MarkdownElementTypes.LINK_LABEL)?.getUnescapedTextInNode(content)
        } else if (!onlyDefinitions && node.type == MarkdownElementTypes.INLINE_LINK) {
            node.findChildOfType(MarkdownElementTypes.LINK_TEXT)?.getUnescapedTextInNode(content)
        } else if (!onlyDefinitions && node.type == MarkdownElementTypes.AUTOLINK) {
            linkOnly = true
            (node.children.firstOrNull { it.type.name == MarkdownElementTypes.AUTOLINK.name } ?: node).getUnescapedTextInNode(content)
        } else {
            null
        }

        if (linkLabel != null) {
            val destination = if (linkOnly) {
                linkLabel
            } else {
                node.findLinkDestination(content)
            }
            store[linkLabel] = destination
        }
    }
}


/**
 * Resolves a [TextUnit] to pixels without crashing on non-`sp` units.
 *
 * [TextUnit.toPx] only supports `sp`; calling it on an `em` (or unspecified)
 * value throws. This resolves:
 * - `sp` -> via density
 * - `em` -> [relativeToPx] (the value it is relative to, e.g. the font size) scaled by the em factor
 * - unspecified / unknown -> `0f`
 */
internal fun Density.toPxOrZero(unit: TextUnit, relativeToPx: Float = 0f): Float = when (unit.type) {
    TextUnitType.Sp -> unit.toPx()
    TextUnitType.Em -> unit.value * relativeToPx
    else -> 0f
}

/**
 * Extension property to get the `SpanStyle` for inline code text.
 * This style is defined by the `inlineCode` typography and the current markdown colors.
 */
val MarkdownTypography.codeSpanStyle: SpanStyle
    @Composable
    get() = inlineCode.copy(
        background = LocalMarkdownColors.current.inlineCodeBackground
    ).toSpanStyle()

/** The highlight style defined by the markdown colors, preserving the surrounding typography. */
internal val MarkdownColors.highlightSpanStyle: SpanStyle
    get() = SpanStyle(color = highlightText, background = highlightBackground)
