package com.mikepenz.markdown.compose

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.parser.movedBy
import com.mikepenz.markdown.utils.MAX_NESTING_DEPTH

/**
 * Renders a block with the component for its type.
 *
 * Blocks without one are rendered through their children, unless there is a [MarkdownComponents.custom] component.
 * Blocks nested deeper than 50 levels show their plain source.
 *
 * @param node The block to render.
 * @param components The [MarkdownComponents] instance containing the components to use.
 * @param content The original markdown content string.
 * @param includeSpacer Whether to include spacers before the element, one plus another for every line break in the
 * [content] since the previous element.
 */
@Composable
fun MarkdownElement(
    node: MarkdownNode.Block,
    components: MarkdownComponents,
    content: String,
    includeSpacer: Boolean = true,
) = MarkdownElementInternal(node, components, content, includeSpacer)

@Composable
internal fun MarkdownElementInternal(
    node: MarkdownNode.Block,
    components: MarkdownComponents,
    content: CharSequence,
    includeSpacer: Boolean = true,
) {
    if (includeSpacer) {
        val lineBreaks = remember(node, content) { content.lineBreaksBefore(node.start) }
        repeat(1 + lineBreaks) { Spacer(Modifier.height(LocalMarkdownPadding.current.block)) }
    }
    MarkdownNesting(node, content) {
        when (node) {
            is MarkdownNode.FencedCode -> components.codeFence.Render(node, content)
            is MarkdownNode.IndentedCode -> components.codeBlock.Render(node, content)
            is MarkdownNode.Heading -> components.heading(node).Render(node, content)
            is MarkdownNode.BlockQuote -> components.blockQuote.Render(node, content)
            is MarkdownNode.Paragraph -> components.paragraph.Render(node, content)
            is MarkdownNode.OrderedList -> components.orderedList.Render(node, content)
            is MarkdownNode.BulletList -> components.unorderedList.Render(node, content)
            is MarkdownNode.HorizontalRule -> components.horizontalRule.Render(node, content)
            is MarkdownNode.Table -> components.table.Render(node, content)
            is MarkdownNode.Alert -> components.alert.Render(node, content)
            is MarkdownNode.HtmlBlock, is MarkdownNode.LinkDefinition, is MarkdownNode.CustomBlock -> {
                val custom = components.custom
                if (custom != null) {
                    custom.Render(node, content)
                } else {
                    val inlines = node.children.filterIsInstance<MarkdownNode.Inline>()
                    if (inlines.isNotEmpty()) components.paragraph.Render(MarkdownNode.Paragraph(node.start, node.end, inlines), content)
                    node.children.filterIsInstance<MarkdownNode.Block>().forEach { child ->
                        MarkdownElementInternal(child, components, content, includeSpacer)
                    }
                }
            }
        }
    }
}

@Composable
private fun <N : MarkdownNode> MarkdownComponent<N>.Render(node: N, content: CharSequence) {
    val typography = LocalMarkdownTypography.current
    val model = remember(node, content, typography) {
        if (content is String) {
            MarkdownComponentModel(content = content, node = node, typography = typography)
        } else {
            // still growing: copy only this block, or every block retains the whole document
            MarkdownComponentModel(content = content.substring(node.start, node.end), node = node.movedBy(-node.start), typography = typography)
        }
    }
    this(model)
}

private fun MarkdownComponents.heading(node: MarkdownNode.Heading) = when {
    node.setext -> if (node.level == 1) setextHeading1 else setextHeading2
    else -> when (node.level) {
        1 -> heading1
        2 -> heading2
        3 -> heading3
        4 -> heading4
        5 -> heading5
        else -> heading6
    }
}

private fun CharSequence.lineBreaksBefore(offset: Int): Int {
    var index = offset
    var count = 0
    while (index > 0 && this[index - 1].isWhitespace()) if (this[--index] == '\n') count++
    return count
}

private val LocalMarkdownDepth = staticCompositionLocalOf { 0 }

/** Runs [render] one nesting level deeper, or shows [node] as its plain source once [MAX_NESTING_DEPTH] is reached. */
@Composable
internal fun MarkdownNesting(node: MarkdownNode.Block, content: CharSequence, render: @Composable () -> Unit) {
    // a composition local, so the count carries through custom components
    val depth = LocalMarkdownDepth.current
    // blocks without children cannot recurse
    if (depth < MAX_NESTING_DEPTH || node.children.isEmpty()) {
        CompositionLocalProvider(LocalMarkdownDepth provides depth + 1) { render() }
    } else {
        MarkdownBasicText(text = content.substring(node.start, node.end), style = LocalMarkdownTypography.current.text)
    }
}
