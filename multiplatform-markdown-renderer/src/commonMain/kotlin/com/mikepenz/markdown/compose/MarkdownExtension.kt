package com.mikepenz.markdown.compose

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import com.mikepenz.markdown.utils.MAX_NESTING_DEPTH
import com.mikepenz.markdown.utils.detachFrom
import org.intellij.markdown.MarkdownElementTypes.ATX_1
import org.intellij.markdown.MarkdownElementTypes.ATX_2
import org.intellij.markdown.MarkdownElementTypes.ATX_3
import org.intellij.markdown.MarkdownElementTypes.ATX_4
import org.intellij.markdown.MarkdownElementTypes.ATX_5
import org.intellij.markdown.MarkdownElementTypes.ATX_6
import org.intellij.markdown.MarkdownElementTypes.BLOCK_QUOTE
import org.intellij.markdown.MarkdownElementTypes.CODE_BLOCK
import org.intellij.markdown.MarkdownElementTypes.CODE_FENCE
import org.intellij.markdown.MarkdownElementTypes.IMAGE
import org.intellij.markdown.MarkdownElementTypes.ORDERED_LIST
import org.intellij.markdown.MarkdownElementTypes.PARAGRAPH
import org.intellij.markdown.MarkdownElementTypes.SETEXT_1
import org.intellij.markdown.MarkdownElementTypes.SETEXT_2
import org.intellij.markdown.MarkdownElementTypes.UNORDERED_LIST
import org.intellij.markdown.MarkdownTokenTypes.Companion.EOL
import org.intellij.markdown.MarkdownTokenTypes.Companion.HORIZONTAL_RULE
import org.intellij.markdown.MarkdownTokenTypes.Companion.TEXT
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes.ALERT
import org.intellij.markdown.flavours.gfm.GFMElementTypes.TABLE

/**
 * Handles the rendering of a markdown element based on its [ASTNode.type].
 *
 * This function is responsible for determining the appropriate component to use for rendering
 * It does handle rendering of children recursively. Elements nested deeper than 50 levels show their plain source.
 *
 * @param node The ASTNode representing the markdown element.
 * @param components The [MarkdownComponents] instance containing the components to use.
 * @param content The original markdown content string.
 * @param includeSpacer Whether to include a spacer before rendering the element.
 */
@Composable
fun MarkdownElement(
    node: ASTNode,
    components: MarkdownComponents,
    content: String,
    includeSpacer: Boolean = true,
) = MarkdownElementInternal(node, components, content, includeSpacer)

@Composable
internal fun MarkdownElementInternal(
    node: ASTNode,
    components: MarkdownComponents,
    content: CharSequence,
    includeSpacer: Boolean = true,
) {
    val typography = LocalMarkdownTypography.current
    val model = remember(node, content, typography) {
        // content which is not a String is still growing: copy only this block, or every block retains the whole document
        if (content is String) {
            MarkdownComponentModel(content = content, node = node, typography = typography)
        } else {
            val (text, block) = node.detachFrom(content)
            MarkdownComponentModel(content = text, node = block, typography = typography)
        }
    }
    if (includeSpacer) Spacer(Modifier.height(LocalMarkdownPadding.current.block))
    MarkdownNesting(node, content) {
        var handled = true
        when (node.type) {
            TEXT -> components.text(model)
            EOL -> components.eol(model)
            CODE_FENCE -> components.codeFence(model)
            CODE_BLOCK -> components.codeBlock(model)
            ATX_1 -> components.heading1(model)
            ATX_2 -> components.heading2(model)
            ATX_3 -> components.heading3(model)
            ATX_4 -> components.heading4(model)
            ATX_5 -> components.heading5(model)
            ATX_6 -> components.heading6(model)
            SETEXT_1 -> components.setextHeading1(model)
            SETEXT_2 -> components.setextHeading2(model)
            BLOCK_QUOTE -> components.blockQuote(model)
            PARAGRAPH -> components.paragraph(model)
            ORDERED_LIST -> components.orderedList(model)
            UNORDERED_LIST -> components.unorderedList(model)
            IMAGE -> components.image(model)
            HORIZONTAL_RULE -> components.horizontalRule(model)
            TABLE -> components.table(model)
            ALERT -> components.alert(model)
            else -> {
                handled = components.custom?.invoke(node.type, model) != null
            }
        }

        if (!handled) {
            node.children.forEach { child ->
                MarkdownElementInternal(child, components, content, includeSpacer)
            }
        }
    }
}

private val LocalMarkdownDepth = staticCompositionLocalOf { 0 }

/** Runs [render] one nesting level deeper, or shows [node] as its plain source once [MAX_NESTING_DEPTH] is reached. */
@Composable
internal fun MarkdownNesting(node: ASTNode, content: CharSequence, render: @Composable () -> Unit) {
    // a composition local, so the count carries through custom components
    val depth = LocalMarkdownDepth.current
    // leaves cannot recurse, and the markers among them must not turn into text
    if (depth < MAX_NESTING_DEPTH || node.children.isEmpty()) {
        CompositionLocalProvider(LocalMarkdownDepth provides depth + 1) { render() }
    } else {
        MarkdownBasicText(text = node.getTextInNode(content).toString(), style = LocalMarkdownTypography.current.text)
    }
}
