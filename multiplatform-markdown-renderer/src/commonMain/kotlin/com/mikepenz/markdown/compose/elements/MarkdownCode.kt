package com.mikepenz.markdown.compose.elements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.LocalMarkdownA11yLabels
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownPadding
import com.mikepenz.markdown.compose.LocalMarkdownTypography
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode

@Composable
private fun MarkdownCode(
    code: String,
    language: String? = null,
    style: TextStyle = LocalMarkdownTypography.current.code,
    showHeader: Boolean = false,
) {
    val backgroundCodeColor = LocalMarkdownColors.current.codeBackground
    val codeBackgroundCornerSize = LocalMarkdownDimens.current.codeBackgroundCornerSize
    val codeBlockPadding = LocalMarkdownPadding.current.codeBlock
    MarkdownCodeBackground(
        color = backgroundCodeColor,
        shape = RoundedCornerShape(codeBackgroundCornerSize),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        showHeader = showHeader,
        language = language,
        code = code
    ) {
        MarkdownBasicText(
            text = code,
            style = style,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(codeBlockPadding),
        )
    }
}

@Composable
fun MarkdownCodeFence(
    content: String,
    node: ASTNode,
    style: TextStyle = LocalMarkdownTypography.current.code,
    block: @Composable (String, String?, TextStyle) -> Unit = { code, language, style -> MarkdownCode(code = code, language = language, style = style) },
) {
    // CODE_FENCE_START, FENCE_LANG?, EOL, {CODE_FENCE_CONTENT, EOL // x-times}, CODE_FENCE_END?

    val language = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)?.getTextInNode(content)?.toString()
    if (node.children.size >= 3) {
        block(extractCode(content, node), language, style)
    } else {
        // invalid code block, skipping
    }
}

@Composable
fun MarkdownCodeBlock(
    content: String,
    node: ASTNode,
    style: TextStyle = LocalMarkdownTypography.current.code,
    block: @Composable (String, String?, TextStyle) -> Unit = { code, language, style -> MarkdownCode(code = code, language = language, style = style) },
) {
    val language = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)?.getTextInNode(content)?.toString()
    block(extractCode(content, node), language, style)
}

/** Up to four columns of indentation, the part of an indented code line which is not code. */
private val codeBlockIndent = Regex("^(?: {0,3}\t| {1,4})")

/** The code of a `CODE_FENCE` or `CODE_BLOCK` [node], without the fences and the markers of its containers. */
internal fun extractCode(content: String, node: ASTNode): String {
    // the public composables also show the source of other nodes, e.g. HTML blocks
    if (node.type != MarkdownElementTypes.CODE_FENCE && node.type != MarkdownElementTypes.CODE_BLOCK) {
        return node.getTextInNode(content).toString().replaceIndent()
    }
    val isFence = node.type == MarkdownElementTypes.CODE_FENCE
    // the fence's own indentation is part of CODE_FENCE_START, content lines lose at most that much
    val fenceIndent = if (isFence) node.children.first().getTextInNode(content).takeWhile { it == ' ' }.length else 0
    val body = if (isFence) node.children.dropWhile { it.type != MarkdownTokenTypes.EOL }.drop(1) else node.children
    // only lines and line breaks are code, `>` markers and container indentation are tokens in between
    return buildString {
        body.forEach { child ->
            val text = child.getTextInNode(content).toString().removeSuffix("\r")
            when (child.type) {
                MarkdownTokenTypes.EOL -> append('\n')
                MarkdownTokenTypes.CODE_FENCE_CONTENT -> append(text.drop(text.take(fenceIndent).takeWhile { it == ' ' }.length))
                MarkdownTokenTypes.CODE_LINE -> append(text.replaceFirst(codeBlockIndent, ""))
            }
        }
    }.removeSuffix("\n")
}

@Composable
fun MarkdownCodeBackground(
    color: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    border: BorderStroke? = null,
    elevation: Dp = 0.dp,
    showHeader: Boolean = false,
    language: String? = null,
    code: String = "",
    content: @Composable () -> Unit,
) {
    val a11yLabels = LocalMarkdownA11yLabels.current
    Box(
        modifier = modifier
            .shadow(elevation, shape, clip = false)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .background(color = color, shape = shape)
            .clip(shape)
            .semantics(mergeDescendants = false) {
                isTraversalGroup = true
                contentDescription = if (language.isNullOrBlank()) a11yLabels.codeBlock
                else a11yLabels.codeBlockWithLanguage(language)
            }
            .pointerInput(Unit) {},
        propagateMinConstraints = true
    ) {
        if (showHeader) {
            Column {
                MarkdownCodeTopBar(
                    language = language,
                    code = code
                )
                MarkdownDivider(
                    color = LocalMarkdownColors.current.dividerColor.copy(alpha = 0.3f),
                    thickness = 0.5.dp
                )
                content()
            }
        } else {
            content()
        }
    }
}
