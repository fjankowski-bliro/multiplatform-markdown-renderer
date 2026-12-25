package com.mikepenz.markdown.annotator

import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.utils.MARKDOWN_TAG_IMAGE_URL

/**
 * Extension function to build an `AnnotatedString` from a Markdown string.
 * This function will parse the Markdown content and apply the given styles to the text.
 *
 * It only supports the first paragraph.
 *
 * @param style The base text style to apply.
 * @param annotatorSettings Settings object to adjust different behavior of this annotated string.
 * @param engine The parser to use (default is GFM).
 * @return The constructed `AnnotatedString`.
 */
fun String.buildMarkdownAnnotatedString(
    style: TextStyle,
    annotatorSettings: AnnotatorSettings,
    engine: MarkdownEngine = JetBrainsMarkdownEngine(),
): AnnotatedString {
    val paragraph = engine.parse(this).children.firstOrNull { it is MarkdownNode.Paragraph } ?: return AnnotatedString("")
    return buildMarkdownAnnotatedString(
        textNode = paragraph,
        style = style,
        annotatorSettings = annotatorSettings
    )
}

/**
 * Extension function to build an `AnnotatedString` from a node of this Markdown string.
 *
 * @param textNode The node with the text, e.g. a paragraph, heading or table cell.
 * @param style The base text style to apply.
 * @param annotatorSettings Settings object to adjust different behavior of this annotated string.
 * @return The constructed `AnnotatedString`.
 */
fun String.buildMarkdownAnnotatedString(
    textNode: MarkdownNode,
    style: TextStyle,
    annotatorSettings: AnnotatorSettings,
): AnnotatedString = buildAnnotatedString {
    pushStyle(style.toSpanStyle())
    buildMarkdownAnnotatedString(this@buildMarkdownAnnotatedString, textNode, annotatorSettings)
    pop()
}

/**
 * Appends the text within the given [node], e.g. a paragraph, heading, table cell or link.
 *
 * To append an inline node itself, pass it as a list.
 */
fun AnnotatedString.Builder.buildMarkdownAnnotatedString(
    content: String,
    node: MarkdownNode,
    annotatorSettings: AnnotatorSettings,
) = buildMarkdownAnnotatedString(content, node.children.filterIsInstance<MarkdownNode.Inline>(), annotatorSettings)

/** Appends [children] with their styles, links and images. */
fun AnnotatedString.Builder.buildMarkdownAnnotatedString(
    content: String,
    children: List<MarkdownNode.Inline>,
    annotatorSettings: AnnotatorSettings,
) = appendInlines(content, children, annotatorSettings)

/** @param inLink Whether to append links as text, as links can't contain links. */
private fun AnnotatedString.Builder.appendInlines(
    content: String,
    nodes: List<MarkdownNode.Inline>,
    annotatorSettings: AnnotatorSettings,
    inLink: Boolean = false,
) {
    fun appendStyled(style: SpanStyle, children: List<MarkdownNode.Inline>) =
        withStyle(style) { appendInlines(content, children, annotatorSettings, inLink) }

    val annotate = annotatorSettings.annotator.annotate
    val eolAsNewLine = annotatorSettings.annotator.config.eolAsNewLine
    nodes.forEach { node ->
        if (annotate != null && annotate(content, node)) return@forEach
        when (node) {
            is MarkdownNode.Text -> append(node.text)
            is MarkdownNode.SoftBreak -> append(if (eolAsNewLine) '\n' else ' ')
            is MarkdownNode.HardBreak -> append('\n')
            is MarkdownNode.Emphasis -> appendStyled(SpanStyle(fontStyle = FontStyle.Italic), node.children)
            is MarkdownNode.Strong -> appendStyled(SpanStyle(fontWeight = FontWeight.Bold), node.children)
            is MarkdownNode.Strikethrough -> appendStyled(SpanStyle(textDecoration = TextDecoration.LineThrough), node.children)
            is MarkdownNode.Highlight -> appendStyled(annotatorSettings.highlightSpanStyle, node.children)
            is MarkdownNode.CodeSpan -> withStyle(annotatorSettings.codeSpanStyle) {
                append(" ${if (eolAsNewLine) node.code else node.code.replace('\n', ' ')} ")
            }

            is MarkdownNode.Link -> appendLink(content, node, annotatorSettings, inLink)
            is MarkdownNode.Image -> node.target.resolve(annotatorSettings.referenceLinkHandler)?.let { url ->
                appendInlineContent("${MARKDOWN_TAG_IMAGE_URL}_$url", url)
            }

            // Formulas are not typeset, show their source instead of nothing
            is MarkdownNode.Math -> append(content.substring(node.start, node.end))
            is MarkdownNode.HtmlInline -> Unit
            is MarkdownNode.CustomInline -> appendInlines(content, node.children.filterIsInstance<MarkdownNode.Inline>(), annotatorSettings, inLink)
        }
    }
}

private fun AnnotatedString.Builder.appendLink(
    content: String,
    link: MarkdownNode.Link,
    annotatorSettings: AnnotatorSettings,
    inLink: Boolean,
) {
    val url = link.target.resolve(annotatorSettings.referenceLinkHandler)
    when {
        inLink || url == null && link.target is LinkTarget.Url -> appendInlines(content, link.children, annotatorSettings, inLink)
        url == null -> {
            // Undefined references are shown as written
            append('[')
            appendInlines(content, link.children, annotatorSettings)
            append(content.substring(link.children.lastOrNull()?.end ?: (link.start + 1), link.end))
        }

        else -> {
            val text = link.children.firstOrNull()
            if (link.target is LinkTarget.Url && text is MarkdownNode.Text) annotatorSettings.referenceLinkHandler?.store(text.text, url)
            withLink(LinkAnnotation.Url(url, annotatorSettings.linkTextSpanStyle, annotatorSettings.linkInteractionListener)) {
                appendInlines(content, link.children, annotatorSettings, inLink = true)
            }
        }
    }
}
