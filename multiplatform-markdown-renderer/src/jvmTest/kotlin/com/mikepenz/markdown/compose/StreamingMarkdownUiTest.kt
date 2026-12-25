package com.mikepenz.markdown.compose

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.mikepenz.markdown.compose.components.CurrentComponentsBridge
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.DefaultMarkdownTypography
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.StreamingMarkdownState
import com.mikepenz.markdown.model.StreamingMarkdownStateImpl
import com.mikepenz.markdown.model.parseMarkdown
import kotlinx.coroutines.runBlocking
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class StreamingMarkdownUiTest {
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

    private val document = listOf(
        "# Title",
        "Some **bold** and `code` text.",
        "- one\n- two\n    - nested",
        "| a | b |\n|---|---|\n|  | 2 |\n||x|",
        "```kotlin\nval a = 1\n```",
        "> quoted\n> still quoted",
        "> [!NOTE]\n> alert body",
        "- [x] done",
        "Setext\n---",
        "    indented code",
        "A [link][1].",
        "[1]: https://example.com",
    ).joinToString("\n\n", postfix = "\n")

    @Test
    fun streamedDocumentRendersTheSameTextAsAParsedOne() {
        val streamed = streamedState(document.chunked(7))

        var expected = emptyList<String>()
        runComposeUiTest {
            setContent {
                Markdown(
                    state = parseMarkdown(document),
                    colors = colors,
                    typography = typography,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
            waitForIdle()
            expected = onRoot(useUnmergedTree = true).fetchSemanticsNode().texts()
        }

        runComposeUiTest {
            setContent {
                Markdown(
                    streamingMarkdownState = streamed,
                    colors = colors,
                    typography = typography,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
            waitForIdle()
            assertEquals(expected, onRoot(useUnmergedTree = true).fetchSemanticsNode().texts())
        }
        assertTrue(expected.any { "val a = 1" in it })
    }

    @Test
    fun blockModelsHoldOnlyTheTextOfTheirBlock() = runComposeUiTest {
        val streamed = streamedState(document.chunked(7))
        val seen = mutableSetOf<String>()
        val offsetsMatch = mutableListOf<Boolean>()
        fun recording(component: MarkdownComponent): MarkdownComponent = { model ->
            seen += model.content
            offsetsMatch += model.node.startOffset == 0 && model.node.endOffset == model.content.length
            component(model)
        }
        // only components which are used for top level blocks of this document
        val components = markdownComponents(
            heading1 = recording(CurrentComponentsBridge.heading1),
            table = recording(CurrentComponentsBridge.table),
            codeFence = recording(CurrentComponentsBridge.codeFence),
            blockQuote = recording(CurrentComponentsBridge.blockQuote),
        )

        setContent {
            Markdown(streamingMarkdownState = streamed, colors = colors, typography = typography, components = components)
        }
        waitForIdle()

        val parsed = parseMarkdown(document) as State.Success
        val blocks = parsed.node.children
            .filter { it.type != MarkdownTokenTypes.EOL }
            .map { it.getTextInNode(document).toString() }
        assertEquals(setOf(blocks[0], blocks[3], blocks[4], blocks[5]), seen)
        assertTrue(offsetsMatch.all { it })
    }

    @Test
    fun stableBlockKeepsItsModelAcrossAppends() = runComposeUiTest {
        val streamed = streamedState(listOf("first\n\n"))
        val models = mutableListOf<Pair<String, Any>>()
        fun recording() = markdownComponents(
            paragraph = { model ->
                models += model.content to model.node
                CurrentComponentsBridge.paragraph(model)
            },
        )
        var components by mutableStateOf(recording())
        setContent {
            Markdown(streamingMarkdownState = streamed, colors = colors, typography = typography, components = components)
        }
        waitUntil(timeoutMillis = 5_000) { models.any { it.first == "first" } }

        runBlocking {
            streamed.append("second ")
            streamed.append("paragraph\n\nthird")
        }
        waitUntil(timeoutMillis = 5_000) { models.any { it.first == "third" } }
        // new components recompose every block without changing any of them
        components = recording()
        waitForIdle()

        val first = models.filter { it.first == "first" }
        assertTrue(first.size > 1)
        first.forEach { assertSame(first[0].second, it.second) }
    }

    private fun streamedState(chunks: List<String>): StreamingMarkdownState {
        val state = StreamingMarkdownStateImpl(
            lookupLinks = true,
            flavour = GFMFlavourDescriptor(),
            referenceLinkHandler = ReferenceLinkHandlerImpl(),
        )
        runBlocking { chunks.forEach { state.append(it) } }
        return state
    }

    private fun SemanticsNode.texts(): List<String> =
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + children.flatMap { it.texts() }
}
