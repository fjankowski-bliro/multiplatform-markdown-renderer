package com.mikepenz.markdown.compose.elements

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import com.mikepenz.markdown.compose.LocalMarkdownA11yLabels
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownComponents
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownPadding
import com.mikepenz.markdown.compose.LocalMarkdownTypography
import com.mikepenz.markdown.compose.MarkdownElement
import com.mikepenz.markdown.compose.MarkdownNesting
import com.mikepenz.markdown.parser.MarkdownNode

@Composable
fun MarkdownBlockQuote(
    content: String,
    node: MarkdownNode.BlockQuote,
    style: TextStyle = LocalMarkdownTypography.current.quote,
) {
    val blockQuoteColor = if (style.color.isSpecified) {
        style.color
    } else {
        LocalMarkdownColors.current.text
    }
    val blockQuoteThickness = LocalMarkdownDimens.current.blockQuoteThickness
    val blockQuote = LocalMarkdownPadding.current.blockQuote
    val blockQuoteText = LocalMarkdownPadding.current.blockQuoteText
    val blockQuoteBar = LocalMarkdownPadding.current.blockQuoteBar
    val markdownComponents = LocalMarkdownComponents.current
    val a11yLabels = LocalMarkdownA11yLabels.current

    Column(
        modifier = Modifier
            .semantics { contentDescription = a11yLabels.blockquote }
            .drawBehind {
                val barStart = blockQuoteBar.calculateStartPadding(layoutDirection).toPx()
                val x = if (layoutDirection == LayoutDirection.Rtl) size.width - barStart else barStart
                drawLine(
                    color = blockQuoteColor,
                    strokeWidth = blockQuoteThickness.toPx(),
                    start = Offset(x, blockQuoteBar.calculateTopPadding().toPx()),
                    end = Offset(x, size.height - blockQuoteBar.calculateBottomPadding().toPx())
                )
            }
            .padding(blockQuote)
    ) {
        val blockQuoteEmptyLineHeight = with(LocalDensity.current) {
            when {
                style.lineHeight.isSp -> style.lineHeight.toDp()
                style.fontSize.isSp -> style.fontSize.toDp()
                else -> blockQuoteText.calculateTopPadding() + blockQuoteText.calculateBottomPadding()
            }
        }
        Spacer(Modifier.height(blockQuoteText.calculateTopPadding()))
        node.children.forEachIndexed { index, child ->
            val previous = node.children.getOrNull(index - 1)
            // Stable key by source offset gives each child its own slot and
            // keeps recompositions isolated when a sibling changes.
            key(child.start) {
                if (previous != null) {
                    repeat(content.substring(previous.end, child.start).count { it == '\n' }) {
                        Spacer(Modifier.height(blockQuoteEmptyLineHeight))
                    }
                }
                // nested quotes are set apart from what comes before and after them
                if (previous is MarkdownNode.BlockQuote) Spacer(Modifier.height(blockQuoteText.calculateTopPadding()))
                if (child is MarkdownNode.BlockQuote) {
                    Spacer(Modifier.height(blockQuoteText.calculateBottomPadding()))
                    MarkdownNesting(child, content) { MarkdownBlockQuote(content = content, node = child, style = style) }
                } else {
                    MarkdownElement(
                        node = child,
                        components = markdownComponents,
                        content = content,
                        includeSpacer = false
                    )
                }
            }
        }
        if (node.children.lastOrNull() !is MarkdownNode.BlockQuote) Spacer(Modifier.height(blockQuoteText.calculateBottomPadding()))
    }
}
