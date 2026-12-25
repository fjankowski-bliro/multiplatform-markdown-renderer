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
