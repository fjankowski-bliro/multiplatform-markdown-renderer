package com.mikepenz.markdown.compose.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.mikepenz.markdown.compose.elements.MarkdownAlert
import com.mikepenz.markdown.compose.elements.MarkdownBlockQuote
import com.mikepenz.markdown.compose.elements.MarkdownBulletList
import com.mikepenz.markdown.compose.elements.MarkdownCheckBox
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.MarkdownDivider
import com.mikepenz.markdown.compose.elements.MarkdownHeader
import com.mikepenz.markdown.compose.elements.MarkdownImage
import com.mikepenz.markdown.compose.elements.MarkdownInlineImage
import com.mikepenz.markdown.compose.elements.MarkdownOrderedList
import com.mikepenz.markdown.compose.elements.MarkdownParagraph
import com.mikepenz.markdown.compose.elements.MarkdownTable
import com.mikepenz.markdown.compose.elements.listDepth
import com.mikepenz.markdown.model.MarkdownTypography
import com.mikepenz.markdown.parser.MarkdownNode
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

/**
 * Renders nodes of type [N].
 *
 * A component for a more general type also works for more specific ones, e.g. a `MarkdownComponent<MarkdownNode>` for all.
 */
typealias MarkdownComponent<N> = @Composable (MarkdownComponentModel<N>) -> Unit

/** Renders the blocks that have no component of their own: HTML, link definitions, and those only the parser in use knows. */
typealias CustomMarkdownComponent = MarkdownComponent<MarkdownNode.Block>

/**
 * Model holding data relevant for a component
 */
@Stable
data class MarkdownComponentModel<out N : MarkdownNode>(
    val content: String,
    val node: N,
    val typography: MarkdownTypography,
    val extra: ImmutableMap<String, Any> = persistentMapOf(),
)

fun markdownComponents(
    codeFence: MarkdownComponent<MarkdownNode.FencedCode> = CurrentComponentsBridge.codeFence,
    codeBlock: MarkdownComponent<MarkdownNode.IndentedCode> = CurrentComponentsBridge.codeBlock,
    heading1: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.heading1,
    heading2: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.heading2,
    heading3: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.heading3,
    heading4: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.heading4,
    heading5: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.heading5,
    heading6: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.heading6,
    setextHeading1: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.setextHeading1,
    setextHeading2: MarkdownComponent<MarkdownNode.Heading> = CurrentComponentsBridge.setextHeading2,
    blockQuote: MarkdownComponent<MarkdownNode.BlockQuote> = CurrentComponentsBridge.blockQuote,
    paragraph: MarkdownComponent<MarkdownNode.Paragraph> = CurrentComponentsBridge.paragraph,
    orderedList: MarkdownComponent<MarkdownNode.OrderedList> = CurrentComponentsBridge.orderedList,
    unorderedList: MarkdownComponent<MarkdownNode.BulletList> = CurrentComponentsBridge.unorderedList,
    image: MarkdownComponent<MarkdownNode.Image> = CurrentComponentsBridge.image,
    inlineImage: MarkdownComponent<MarkdownNode> = CurrentComponentsBridge.inlineImage,
    horizontalRule: MarkdownComponent<MarkdownNode.HorizontalRule> = CurrentComponentsBridge.horizontalRule,
    table: MarkdownComponent<MarkdownNode.Table> = CurrentComponentsBridge.table,
    checkbox: MarkdownComponent<MarkdownNode.ListItem> = CurrentComponentsBridge.checkbox,
    alert: MarkdownComponent<MarkdownNode.Alert> = CurrentComponentsBridge.alert,
    custom: CustomMarkdownComponent? = CurrentComponentsBridge.custom,
): MarkdownComponents = DefaultMarkdownComponents(
    codeFence = codeFence,
    codeBlock = codeBlock,
    heading1 = heading1,
    heading2 = heading2,
    heading3 = heading3,
    heading4 = heading4,
    heading5 = heading5,
    heading6 = heading6,
    setextHeading1 = setextHeading1,
    setextHeading2 = setextHeading2,
    blockQuote = blockQuote,
    paragraph = paragraph,
    orderedList = orderedList,
    unorderedList = unorderedList,
    image = image,
    inlineImage = inlineImage,
    horizontalRule = horizontalRule,
    table = table,
    checkbox = checkbox,
    alert = alert,
    custom = custom,
)

/**
 * Interface defining all supported components.
 */
@Immutable
interface MarkdownComponents {
    val codeFence: MarkdownComponent<MarkdownNode.FencedCode>
    val codeBlock: MarkdownComponent<MarkdownNode.IndentedCode>
    val heading1: MarkdownComponent<MarkdownNode.Heading>
    val heading2: MarkdownComponent<MarkdownNode.Heading>
    val heading3: MarkdownComponent<MarkdownNode.Heading>
    val heading4: MarkdownComponent<MarkdownNode.Heading>
    val heading5: MarkdownComponent<MarkdownNode.Heading>
    val heading6: MarkdownComponent<MarkdownNode.Heading>
    val setextHeading1: MarkdownComponent<MarkdownNode.Heading>
    val setextHeading2: MarkdownComponent<MarkdownNode.Heading>
    val blockQuote: MarkdownComponent<MarkdownNode.BlockQuote>
    val paragraph: MarkdownComponent<MarkdownNode.Paragraph>
    val orderedList: MarkdownComponent<MarkdownNode.OrderedList>
    val unorderedList: MarkdownComponent<MarkdownNode.BulletList>
    /** Images that are too large to be shown in their line of text. */
    val image: MarkdownComponent<MarkdownNode.Image>
    /** Images within text. The `content` is the URL, and the node the one that contains the image. */
    val inlineImage: MarkdownComponent<MarkdownNode>
    val horizontalRule: MarkdownComponent<MarkdownNode.HorizontalRule>
    val table: MarkdownComponent<MarkdownNode.Table>
    /** The checkbox of a task, in place of the bullet. */
    val checkbox: MarkdownComponent<MarkdownNode.ListItem>
    val alert: MarkdownComponent<MarkdownNode.Alert>
    val custom: CustomMarkdownComponent?
}

@Immutable
private data class DefaultMarkdownComponents(
    override val codeFence: MarkdownComponent<MarkdownNode.FencedCode>,
    override val codeBlock: MarkdownComponent<MarkdownNode.IndentedCode>,
    override val heading1: MarkdownComponent<MarkdownNode.Heading>,
    override val heading2: MarkdownComponent<MarkdownNode.Heading>,
    override val heading3: MarkdownComponent<MarkdownNode.Heading>,
    override val heading4: MarkdownComponent<MarkdownNode.Heading>,
    override val heading5: MarkdownComponent<MarkdownNode.Heading>,
    override val heading6: MarkdownComponent<MarkdownNode.Heading>,
    override val setextHeading1: MarkdownComponent<MarkdownNode.Heading>,
    override val setextHeading2: MarkdownComponent<MarkdownNode.Heading>,
    override val blockQuote: MarkdownComponent<MarkdownNode.BlockQuote>,
    override val paragraph: MarkdownComponent<MarkdownNode.Paragraph>,
    override val orderedList: MarkdownComponent<MarkdownNode.OrderedList>,
    override val unorderedList: MarkdownComponent<MarkdownNode.BulletList>,
    override val image: MarkdownComponent<MarkdownNode.Image>,
    override val inlineImage: MarkdownComponent<MarkdownNode>,
    override val horizontalRule: MarkdownComponent<MarkdownNode.HorizontalRule>,
    override val table: MarkdownComponent<MarkdownNode.Table>,
    override val checkbox: MarkdownComponent<MarkdownNode.ListItem>,
    override val alert: MarkdownComponent<MarkdownNode.Alert>,
    override val custom: CustomMarkdownComponent?,
) : MarkdownComponents

/**
 * Adapts the universal signature @Composable (MarkdownComponentModel) -> Unit to the existing components.
 */
object CurrentComponentsBridge {
    val codeFence: MarkdownComponent<MarkdownNode.FencedCode> = {
        MarkdownCodeFence(it.content, it.node, style = it.typography.code)
    }
    val codeBlock: MarkdownComponent<MarkdownNode.IndentedCode> = {
        MarkdownCodeBlock(it.content, it.node, style = it.typography.code)
    }
    val heading1: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h1)
    }
    val heading2: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h2)
    }
    val heading3: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h3)
    }
    val heading4: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h4)
    }
    val heading5: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h5)
    }
    val heading6: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h6)
    }
    val setextHeading1: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h1)
    }
    val setextHeading2: MarkdownComponent<MarkdownNode.Heading> = {
        MarkdownHeader(it.content, it.node, style = it.typography.h2)
    }
    val blockQuote: MarkdownComponent<MarkdownNode.BlockQuote> = {
        MarkdownBlockQuote(it.content, it.node, style = it.typography.quote)
    }
    val paragraph: MarkdownComponent<MarkdownNode.Paragraph> = {
        MarkdownParagraph(it.content, it.node, style = it.typography.paragraph)
    }
    val orderedList: MarkdownComponent<MarkdownNode.OrderedList> = {
        MarkdownOrderedList(it.content, it.node, style = it.typography.ordered, it.listDepth)
    }
    val unorderedList: MarkdownComponent<MarkdownNode.BulletList> = {
        MarkdownBulletList(it.content, it.node, style = it.typography.bullet, it.listDepth)
    }
    val image: MarkdownComponent<MarkdownNode.Image> = {
        MarkdownImage(it.content, it.node)
    }
    val inlineImage: MarkdownComponent<MarkdownNode> = {
        MarkdownInlineImage(it.content, it.node)
    }
    val horizontalRule: MarkdownComponent<MarkdownNode.HorizontalRule> = {
        MarkdownDivider(Modifier.fillMaxWidth())
    }
    val table: MarkdownComponent<MarkdownNode.Table> = {
        MarkdownTable(it.content, it.node, style = it.typography.table)
    }
    val checkbox: MarkdownComponent<MarkdownNode.ListItem> = {
        MarkdownCheckBox(it.content, it.node, style = it.typography.text)
    }
    val alert: MarkdownComponent<MarkdownNode.Alert> = {
        MarkdownAlert(it.content, it.node, style = it.typography.alertTitle)
    }
    val custom: CustomMarkdownComponent? = null
}
