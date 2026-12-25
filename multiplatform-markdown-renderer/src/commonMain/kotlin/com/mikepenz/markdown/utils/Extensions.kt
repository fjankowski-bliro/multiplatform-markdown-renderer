package com.mikepenz.markdown.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.model.MarkdownColors
import com.mikepenz.markdown.model.MarkdownTypography
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownNode

/**
 * Tag used to indicate an image url for inline content. Required for rendering.
 */
const val MARKDOWN_TAG_IMAGE_URL = "MARKDOWN_IMAGE_URL"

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

/** A paragraph showing [content] as it is, for content which is not parsed. */
internal fun plainSource(content: String) =
    MarkdownNode.Paragraph(0, content.length, listOf(MarkdownNode.Text(0, content.length, content)))

/** Collects where the links, images and link definitions in [node] point to, by their label or text in brackets. */
internal fun lookupLinkDefinitions(store: MutableMap<String, String?>, node: MarkdownNode, content: CharSequence) {
    when (node) {
        is MarkdownNode.LinkDefinition -> store["[${node.label}]"] = node.destination
        is MarkdownNode.Image -> (node.target as? LinkTarget.Url)?.let { store["[${node.alt.orEmpty()}]"] = it.destination }
        is MarkdownNode.Link -> (node.target as? LinkTarget.Url)?.let { target ->
            // Plain URLs and email addresses are not included
            if (content[node.start] == '[') {
                val text = content.substring(node.start + 1, node.children.lastOrNull()?.end ?: (node.start + 1))
                store["[${EntityConverter.replaceEntities(text, processEntities = false, processEscapes = true)}]"] = target.destination
            } else if (content[node.start] == '<' && !target.destination.startsWith("mailto:")) {
                store[target.destination] = target.destination
            }
        }

        else -> Unit
    }
    node.children.forEach { lookupLinkDefinitions(store, it, content) }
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
