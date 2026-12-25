package com.mikepenz.markdown.compose

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.DefaultMarkdownTypography
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.StreamingMarkdownStateImpl
import com.mikepenz.markdown.model.parseMarkdown
import kotlinx.coroutines.runBlocking
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DeepNestingUiTest {
    private val colors = DefaultMarkdownColors(
        text = Color.Black,
        codeBackground = Color.LightGray,
        inlineCodeBackground = Color.LightGray,
        dividerColor = Color.Gray,
        tableBackground = Color.White,
        highlightText = Color.Black,
        highlightBackground = Color.Yellow,
    )
    private val style = TextStyle.Default
    private val typography = DefaultMarkdownTypography(
        style, style, style, style, style, style, style, style, style, style, style, style, style, style,
        TextLinkStyles(), style,
    )

    private val quotes = ">".repeat(10_000) + " quoted"
    private val inline = "*a ".repeat(5_000) + "inline" + " a*".repeat(5_000)

    /** Each document with a word of its innermost element, which has to survive. */
    private val documents = listOf(
        quotes to "quoted",
        "- ".repeat(1_000) + "listed" to "listed",
        "1. ".repeat(1_000) + "ordered" to "ordered",
        "> - ".repeat(1_000) + "mixed" to "mixed",
        "> [!NOTE]\n> " + quotes to "quoted",
        inline to "inline",
        "~~a ".repeat(5_000) + "struck" + " a~~".repeat(5_000) to "struck",
        "[" + "**a ".repeat(2_000) + "www.example.com" + " a**".repeat(2_000) + "](https://example.org)" to "www.example.com",
        "![$inline](https://example.org/picture.png)" to "picture.png",
        "[".repeat(5_000) + "bracketed" + "]".repeat(5_000) to "bracketed",
    )

    @Test
    fun deeplyNestedContentRenders() = documents.forEach { (document, word) ->
        val state = assertIs<State.Success>(parseMarkdown(document))
        runComposeUiTest {
            setContent {
                Markdown(state = state, colors = colors, typography = typography, modifier = Modifier.verticalScroll(rememberScrollState()))
            }
            waitForIdle()
            assertTrue(onRoot(useUnmergedTree = true).fetchSemanticsNode().texts().any { word in it }, word)
        }
    }

    @Test
    fun deeplyNestedContentRendersWhileStreaming() = documents.forEach { (document, word) ->
        val streamed = StreamingMarkdownStateImpl(
            lookupLinks = true,
            flavour = GFMFlavourDescriptor(),
            referenceLinkHandler = ReferenceLinkHandlerImpl(),
        )
        runBlocking { document.chunked(4_000).forEach { streamed.append(it) } }
        runComposeUiTest {
            setContent {
                Markdown(streamingMarkdownState = streamed, colors = colors, typography = typography, modifier = Modifier.verticalScroll(rememberScrollState()))
            }
            waitForIdle()
            assertTrue(onRoot(useUnmergedTree = true).fetchSemanticsNode().texts().any { word in it }, word)
        }
    }

    @Test
    fun capHoldsForCustomComponentsCallingMarkdownElement() = runComposeUiTest {
        val state = parseMarkdown(quotes)
        val seen = mutableSetOf<ASTNode>()
        val components = markdownComponents(
            blockQuote = { model ->
                seen += model.node
                val current = LocalMarkdownComponents.current
                model.node.children.forEach { MarkdownElement(it, current, model.content) }
            },
        )
        setContent {
            Markdown(state = state, colors = colors, typography = typography, components = components)
        }
        waitForIdle()
        assertEquals(50, seen.size)
    }

    private fun SemanticsNode.texts(): List<String> =
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + children.flatMap { it.texts() }
}
