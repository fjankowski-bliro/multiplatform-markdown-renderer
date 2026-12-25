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
import com.mikepenz.markdown.parser.JetBrainsNodeConverter
import com.mikepenz.markdown.parser.MarkdownNode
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

/** `replaceIndent` removes a blank first and last line, the added ones keep it from removing those of the code. */
private fun String.withoutIndent() = "\n$this\n".replaceIndent()

@Composable
fun MarkdownCodeFence(
    node: MarkdownNode.FencedCode,
    style: TextStyle = LocalMarkdownTypography.current.code,
    block: @Composable (String, String?, TextStyle) -> Unit = { code, language, style -> MarkdownCode(code = code, language = language, style = style) },
) {
    block(node.code.withoutIndent(), node.info, style)
}

@Composable
fun MarkdownCodeFence(
    content: String,
    node: ASTNode,
    style: TextStyle = LocalMarkdownTypography.current.code,
    block: @Composable (String, String?, TextStyle) -> Unit = { code, language, style -> MarkdownCode(code = code, language = language, style = style) },
) {
    // Without a line break after the opening fence there is no code yet, e.g. while streaming
    if (node.findChildOfType(MarkdownTokenTypes.EOL) == null) return
    val fence = JetBrainsNodeConverter(content).blocks(listOf(node)).firstOrNull() as? MarkdownNode.FencedCode ?: return
    MarkdownCodeFence(fence, style, block)
}

@Composable
fun MarkdownCodeBlock(
    node: MarkdownNode.IndentedCode,
    style: TextStyle = LocalMarkdownTypography.current.code,
    block: @Composable (String, String?, TextStyle) -> Unit = { code, language, style -> MarkdownCode(code = code, language = language, style = style) },
) {
    block(node.code.withoutIndent(), null, style)
}

@Composable
fun MarkdownCodeBlock(
    content: String,
    node: ASTNode,
    style: TextStyle = LocalMarkdownTypography.current.code,
    block: @Composable (String, String?, TextStyle) -> Unit = { code, language, style -> MarkdownCode(code = code, language = language, style = style) },
) {
    val code = JetBrainsNodeConverter(content).blocks(listOf(node)).firstOrNull()
    if (code is MarkdownNode.IndentedCode) {
        MarkdownCodeBlock(code, style, block)
    } else {
        // Custom components also use this to show the source of other nodes
        val language = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)?.getTextInNode(content)?.toString()
        block(node.getTextInNode(content).toString().replaceIndent(), language, style)
    }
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
