package com.mikepenz.markdown.annotator

import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.ReferenceLinkHandler
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.utils.MARKDOWN_TAG_IMAGE_URL
import com.mikepenz.markdown.utils.PLAIN_SOURCE
import com.mikepenz.markdown.utils.findLinkDestination
import com.mikepenz.markdown.utils.getDecodedTextInNode
import com.mikepenz.markdown.utils.getUnescapedTextInNode
import com.mikepenz.markdown.utils.innerList
import com.mikepenz.markdown.utils.isNestedTooDeep
import com.mikepenz.markdown.utils.mapAutoLinkToType
import com.mikepenz.markdown.utils.preOrder
import com.mikepenz.markdown.utils.resolveImageLink
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

/**
 * Extension function to build an `AnnotatedString` from a Markdown string.
 * This function will parse the Markdown content and apply the given styles to the text.
 *
 * It only supports TEXT and PARAGRAPH nodes.
 *
 * @param style The base text style to apply.
 * @param linkTextSpanStyle The style to apply to link text.
 * @param codeSpanStyle The style to apply to code spans.
 * @param flavour The Markdown flavour descriptor to use (default is GFM).
 * @param annotator An optional annotator for additional processing.
 * @return The constructed `AnnotatedString`.
 */
@Deprecated(
    message = "This function is deprecated. Use the new `annotatorSettings` function to create a settings object.",
    replaceWith = ReplaceWith("buildMarkdownAnnotatedString(style, annotatorSettings, flavour)")
)
fun String.buildMarkdownAnnotatedString(
    style: TextStyle,
    linkTextSpanStyle: SpanStyle = style.toSpanStyle(),
    codeSpanStyle: SpanStyle = style.toSpanStyle(),
    flavour: MarkdownFlavourDescriptor = GFMFlavourDescriptor(),
    annotator: MarkdownAnnotator = markdownAnnotator(),
    referenceLinkHandler: ReferenceLinkHandler? = null,
    linkInteractionListener: LinkInteractionListener? = null,
) = buildMarkdownAnnotatedString(
    style = style,
    annotatorSettings = DefaultAnnotatorSettings(
        linkTextSpanStyle = TextLinkStyles(style = linkTextSpanStyle),
        codeSpanStyle = codeSpanStyle,
        annotator = annotator,
        highlightSpanStyle = style.toSpanStyle(),
        referenceLinkHandler = referenceLinkHandler,
        linkInteractionListener = linkInteractionListener
    ),
    flavour = flavour
)

/**
 * Extension function to build an `AnnotatedString` from a Markdown string.
 * This function will parse the Markdown content and apply the given styles to the text.
 *
 * It only supports TEXT and PARAGRAPH nodes.
 *
 * @param style The base text style to apply.
 * @param flavour The Markdown flavour descriptor to use (default is GFM).
 * @param annotatorSettings Settings object to adjust different behavior of this annotated string.
 * @return The constructed `AnnotatedString`.
 */
fun String.buildMarkdownAnnotatedString(
    style: TextStyle,
    annotatorSettings: AnnotatorSettings,
    flavour: MarkdownFlavourDescriptor = GFMFlavourDescriptor(),
): AnnotatedString {
    val content = this
    val parsedTree = MarkdownParser(
        flavour = flavour,
        cancellationToken = CancellationToken.NonCancellable,
    ).buildMarkdownTreeFromString(content as CharSequence)
    val textNode = parsedTree.children.firstOrNull { node ->
        node.type == MarkdownTokenTypes.TEXT || node.type == MarkdownElementTypes.PARAGRAPH
    }
    if (textNode == null) return buildAnnotatedString { }
    return content.buildMarkdownAnnotatedString(
        textNode = textNode,
        style = style,
        annotatorSettings = annotatorSettings
    )
}

/**
 * Extension function to build an `AnnotatedString` from a Markdown string.
 * This function will parse the Markdown content and apply the given styles to the text.
 *
 * It only supports TEXT and PARAGRAPH nodes.
 *
 * @param textNode The AST node representing the text.
 * @param style The base text style to apply.
 * @param annotatorSettings Settings object to adjust different behavior of this annotated string.
 * @return The constructed `AnnotatedString`.
 */
fun String.buildMarkdownAnnotatedString(
    textNode: ASTNode,
    style: TextStyle,
    annotatorSettings: AnnotatorSettings,
): AnnotatedString = buildAnnotatedString {
    pushStyle(style.toSpanStyle())
    buildMarkdownAnnotatedString(this@buildMarkdownAnnotatedString, textNode, annotatorSettings)
    pop()
}

/**
 * Appends a Markdown link to the `AnnotatedString.Builder`.
 *
 * @param content The content string.
 * @param node The AST node representing the link.
 * @param annotatorSettings Settings object to adjust different behavior of this annotated string.
 */
fun AnnotatedString.Builder.appendMarkdownLink(
    content: String,
    node: ASTNode,
    annotatorSettings: AnnotatorSettings,
) {
    val linkText = node.findChildOfType(MarkdownElementTypes.LINK_TEXT)?.children?.innerList()
    if (linkText == null) {
        append(node.getUnescapedTextInNode(content))
        return
    }
    val text = linkText.firstOrNull()?.getUnescapedTextInNode(content)
    val destination = node.findLinkDestination(content)
    val linkLabel = node.findChildOfType(MarkdownElementTypes.LINK_LABEL)?.getUnescapedTextInNode(content)
    val annotation = destination ?: linkLabel

    if (annotation != null) {
        if (text != null) annotatorSettings.referenceLinkHandler?.store(text, annotation)
        withLink(LinkAnnotation.Url(annotation, annotatorSettings.linkTextSpanStyle, annotatorSettings.linkInteractionListener)) {
            buildMarkdownAnnotatedString(content, linkText.mapAutoLinksIfAny(), annotatorSettings)
        }
    } else {
        buildMarkdownAnnotatedString(content, linkText, annotatorSettings)
    }
}

/**
 * Appends a Markdown reference to the `AnnotatedString.Builder`.
 *
 * @param content The content string.
 * @param node The AST node representing the link.
 * @param annotatorSettings Settings object to adjust different behavior of this annotated string.
 */
fun AnnotatedString.Builder.appendMarkdownReference(
    content: String,
    node: ASTNode,
    annotatorSettings: AnnotatorSettings,
) {
    val full = node.type == MarkdownElementTypes.FULL_REFERENCE_LINK
    val labelNode = node.findChildOfType(MarkdownElementTypes.LINK_LABEL)
    val linkText = if (full) {
        node.findChildOfType(MarkdownElementTypes.LINK_TEXT)?.children?.innerList()
    } else {
        labelNode?.children?.innerList()
    }

    if (linkText == null || labelNode == null) {
        append(node.getUnescapedTextInNode(content))
        return
    }

    val label = labelNode.getUnescapedTextInNode(content)
    val url = annotatorSettings.referenceLinkHandler?.find(label)?.takeIf { it.isNotEmpty() }

    if (url != null) {
        withLink(LinkAnnotation.Url(url, annotatorSettings.linkTextSpanStyle, annotatorSettings.linkInteractionListener)) {
            buildMarkdownAnnotatedString(content, linkText.mapAutoLinksIfAny(), annotatorSettings)
        }
    } else {
        // if no reference is found, reference links are rendered as their individual components
        val linkText = node.findChildOfType(MarkdownElementTypes.LINK_TEXT)
        if (linkText != null) {
            buildMarkdownAnnotatedString(content, linkText, annotatorSettings)
        }
        buildMarkdownAnnotatedString(content, labelNode, annotatorSettings)
    }
}

// mapAutoLinkToType() rebuilds composites without a parent, which hides an enclosing table cell from code spans
private fun List<ASTNode>.mapAutoLinksIfAny(): List<ASTNode> =
    flatMap { if (it.containsAutoLink()) listOf(it).mapAutoLinkToType() else listOf(it) }

private fun ASTNode.containsAutoLink(): Boolean = preOrder { it.type != MarkdownElementTypes.CODE_SPAN }.any {
    it.type == GFMTokenTypes.GFM_AUTOLINK || it.type == MarkdownElementTypes.AUTOLINK || it.type == MarkdownTokenTypes.EMAIL_AUTOLINK
}

/**
 * Appends an auto-detected link to the `AnnotatedString.Builder`.
 *
 * @param content The content string.
 * @param node The AST node representing the auto link.
 * @param annotatorSettings The style to apply to the link text.
 */
fun AnnotatedString.Builder.appendAutoLink(
    content: String,
    node: ASTNode,
    annotatorSettings: AnnotatorSettings,
) {
    val targetNode = node.children.firstOrNull {
        it.type.name == MarkdownElementTypes.AUTOLINK.name
    } ?: node
    val destination = targetNode.getUnescapedTextInNode(content)
    val text = targetNode.getDecodedTextInNode(content)
    // GFM: a `www.` autolink is an http link, without a scheme there is nothing to open it with
    val url = if (text.startsWith("www.", ignoreCase = true)) "http://$text" else text

    annotatorSettings.referenceLinkHandler?.store(destination, destination)
    withLink(LinkAnnotation.Url(url, annotatorSettings.linkTextSpanStyle, linkInteractionListener = annotatorSettings.linkInteractionListener)) {
        append(text)
    }
}

/**
 * Appends an email auto-link without its surrounding angle brackets.
 */
private fun AnnotatedString.Builder.appendEmailAutoLink(
    content: String,
    node: ASTNode,
    annotatorSettings: AnnotatorSettings,
) {
    val email = node.getUnescapedTextInNode(content)
    val destination = "mailto:$email"

    annotatorSettings.referenceLinkHandler?.store(email, destination)
    withLink(LinkAnnotation.Url(destination, annotatorSettings.linkTextSpanStyle, linkInteractionListener = annotatorSettings.linkInteractionListener)) {
        append(email)
    }
}

/**
 * Appends the raw source of a code span, as its content is literal: no escapes, links or elements apply.
 */
private fun AnnotatedString.Builder.appendCodeSpanContent(
    content: String,
    node: ASTNode,
    annotatorSettings: AnnotatorSettings,
) {
    val annotate = annotatorSettings.annotator.annotate
    val eol = if (annotatorSettings.annotator.config.eolAsNewLine) '\n' else ' '
    // GFM unescapes `\|` in table cells, even inside code
    val inCell = generateSequence(node.parent) { it.parent }.any { it.type == GFMTokenTypes.CELL }
    var lineStart = false
    val tokens = node.children.innerList().filterNot { child ->
        // quote markers and indentation of a continuation line are not part of the code
        val linePrefix = lineStart && (child.type == MarkdownTokenTypes.BLOCK_QUOTE || child.type == MarkdownTokenTypes.WHITE_SPACE)
        if (!linePrefix) lineStart = child.type == MarkdownTokenTypes.EOL
        // the CR of a CRLF is its own token, which would hide the line ending from the check below
        linePrefix || child.getTextInNode(content).toString() == "\r"
    }
    // CommonMark drops one space or line ending from each end if both have one, unless there is nothing else
    val strip = tokens.any { token -> token.getTextInNode(content).any { it !in " \r\n" } } &&
        tokens.first().getTextInNode(content).first() in " \n" && tokens.last().getTextInNode(content).last() in " \n"

    tokens.forEachIndexed { index, child ->
        if (annotate != null && annotate(content, child)) return@forEachIndexed
        var text = if (child.type == MarkdownTokenTypes.EOL) eol.toString() else child.getTextInNode(content).toString().replace("\r", "")
        if (strip && index == 0) text = text.drop(1)
        if (strip && index == tokens.lastIndex) text = text.dropLast(1)
        append(if (inCell) text.replace("\\|", "|") else text)
    }
}

/**
 * Builds an [AnnotatedString] with the contents of the given Markdown [ASTNode] node.
 *
 * This method automatically constructs the string with child components like:
 * - Paragraph
 * - Image
 * - Strong
 * - ...
 */
fun AnnotatedString.Builder.buildMarkdownAnnotatedString(
    content: String,
    node: ASTNode,
    annotatorSettings: AnnotatorSettings,
) = buildMarkdownAnnotatedString(
    content = content,
    children = node.children,
    annotatorSettings = annotatorSettings,
)

/**
 * Builds an [AnnotatedString] with the contents of the given Markdown [ASTNode] node.
 *
 * This method automatically constructs the string with child components like:
 * - Paragraph
 * - Image
 * - Strong
 * - ...
 */
fun AnnotatedString.Builder.buildMarkdownAnnotatedString(
    content: String,
    children: List<ASTNode>,
    annotatorSettings: AnnotatorSettings,
) {
    // every level of inline nesting recurses through here, custom annotators included
    if (children.firstOrNull()?.parent?.isNestedTooDeep() == true) {
        append(content.substring(children.first().startOffset, children.last().endOffset))
        return
    }
    val annotate = annotatorSettings.annotator.annotate
    val eolAsNewLine = annotatorSettings.annotator.config.eolAsNewLine
    var skipIfNext: Any? = null
    children.forEachIndexed { index, child ->
        if (skipIfNext == null || skipIfNext != child.type) {
            if (annotate == null || !annotate(content, child)) {
                val parentType = child.parent?.type

                when (child.type) {
                    // Element types
                    MarkdownElementTypes.PARAGRAPH -> buildMarkdownAnnotatedString(content = content, node = child, annotatorSettings = annotatorSettings)

                    MarkdownElementTypes.IMAGE -> child.resolveImageLink(content, annotatorSettings.referenceLinkHandler)?.let { imageUrl ->
                        appendInlineContent("${MARKDOWN_TAG_IMAGE_URL}_$imageUrl", imageUrl)
                    }

                    MarkdownElementTypes.EMPH -> {
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        buildMarkdownAnnotatedString(content, child, annotatorSettings)
                        pop()
                    }

                    MarkdownElementTypes.STRONG -> {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        buildMarkdownAnnotatedString(content, child, annotatorSettings)
                        pop()
                    }

                    GFMElementTypes.STRIKETHROUGH -> {
                        pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                        buildMarkdownAnnotatedString(content, child, annotatorSettings)
                        pop()
                    }

                    MarkdownElementTypes.CODE_SPAN -> {
                        pushStyle(annotatorSettings.codeSpanStyle)
                        append(' ')
                        appendCodeSpanContent(content, child, annotatorSettings)
                        append(' ')
                        pop()
                    }

                    MarkdownElementTypes.AUTOLINK -> appendAutoLink(content, child, annotatorSettings)
                    MarkdownElementTypes.INLINE_LINK -> appendMarkdownLink(content, child, annotatorSettings)
                    MarkdownElementTypes.SHORT_REFERENCE_LINK -> appendMarkdownReference(content, child, annotatorSettings)
                    MarkdownElementTypes.FULL_REFERENCE_LINK -> appendMarkdownReference(content, child, annotatorSettings)

                    // GFM math ($...$ and $$...$$). We don't typeset LaTeX, but the raw source
                    // must survive: without these branches the whole span (delimiters and the
                    // content between them) falls through to `else` and is silently dropped, so
                    // e.g. "Pay bills $100 and $50" renders as "Pay bills 50".
                    GFMElementTypes.INLINE_MATH, GFMElementTypes.BLOCK_MATH, PLAIN_SOURCE ->
                        append(child.getTextInNode(content))

                    GFMElementTypes.HIGHLIGHT -> {
                        pushStyle(annotatorSettings.highlightSpanStyle)
                        // Each delimiter consists of two EQUALS tokens. Keep any equals signs
                        // inside the span, and recursively render its inline formatting.
                        buildMarkdownAnnotatedString(content, child.children.drop(2).dropLast(2), annotatorSettings)
                        pop()
                    }

                    // Token Types
                    MarkdownTokenTypes.TEXT -> append(child.getDecodedTextInNode(content))
                    MarkdownTokenTypes.EMAIL_AUTOLINK -> if (parentType == MarkdownElementTypes.LINK_TEXT) {
                        append(child.getUnescapedTextInNode(content))
                    } else appendEmailAutoLink(content, child, annotatorSettings)

                    GFMTokenTypes.GFM_AUTOLINK -> if (parentType == MarkdownElementTypes.LINK_TEXT) {
                        append(child.getDecodedTextInNode(content))
                    } else appendAutoLink(content, child, annotatorSettings)

                    GFMTokenTypes.DOLLAR -> append('$')
                    GFMTokenTypes.EQUALS -> append('=')

                    MarkdownTokenTypes.SINGLE_QUOTE -> append('\'')
                    MarkdownTokenTypes.DOUBLE_QUOTE -> append('\"')
                    MarkdownTokenTypes.LPAREN -> append('(')
                    MarkdownTokenTypes.RPAREN -> append(')')
                    MarkdownTokenTypes.LBRACKET -> append('[')
                    MarkdownTokenTypes.RBRACKET -> append(']')
                    // Email auto-links are parsed as sibling LT, EMAIL_AUTOLINK, and GT tokens.
                    MarkdownTokenTypes.LT -> if (children.getOrNull(index + 1)?.type != MarkdownTokenTypes.EMAIL_AUTOLINK) append('<')
                    MarkdownTokenTypes.GT -> if (children.getOrNull(index - 1)?.type != MarkdownTokenTypes.EMAIL_AUTOLINK) append('>')
                    MarkdownTokenTypes.COLON -> append(':')
                    MarkdownTokenTypes.EXCLAMATION_MARK -> append('!')
                    MarkdownTokenTypes.BACKTICK -> append('`')
                    MarkdownTokenTypes.HARD_LINE_BREAK -> {
                        append('\n')
                        skipIfNext = MarkdownTokenTypes.EOL
                    }

                    MarkdownTokenTypes.EMPH -> {
                        if (parentType != MarkdownElementTypes.EMPH && parentType != MarkdownElementTypes.STRONG) {
                            append(child.getTextInNode(content))
                        }
                    }

                    MarkdownTokenTypes.EOL -> if (eolAsNewLine) append('\n') else append(' ')
                    MarkdownTokenTypes.WHITE_SPACE -> if (length > 0) append(' ')
                    MarkdownTokenTypes.BLOCK_QUOTE -> {
                        skipIfNext = MarkdownTokenTypes.WHITE_SPACE
                    }

                    else -> {
                        // `~` is not a specific `MarkdownTokenTypes`
                        if (child.type.name == "~" && parentType != GFMElementTypes.STRIKETHROUGH) {
                            append(child.getTextInNode(content))
                        }
                    }
                }
            }
        } else {
            skipIfNext = null
        }
    }
}
