package com.mikepenz.markdown.compose

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import com.mikepenz.markdown.colors
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.StreamingMarkdownStateImpl
import com.mikepenz.markdown.model.parseMarkdown
import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.parser.MarkdownStream
import com.mikepenz.markdown.texts
import com.mikepenz.markdown.typography
import com.mikepenz.markdown.utils.scanContainerPrefix
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DeepNestingUiTest {
    private val quotes = ">".repeat(190) + " quoted"
    private val inline = "*a ".repeat(5_000) + "inline" + " a*".repeat(5_000)

    /** Each document with a word of its innermost element, which has to survive. */
    private val documents = listOf(
        quotes to "quoted",
        "- ".repeat(99) + "listed" to "listed",
        "1. ".repeat(60) + "ordered" to "ordered",
        "> - ".repeat(49) + "mixed" to "mixed",
        "> [!NOTE]\n> " + quotes to "quoted",
        inline to "inline",
        "~~a ".repeat(5_000) + "struck" + " a~~".repeat(5_000) to "struck",
        "==a ".repeat(5_000) + "lit" + " a==".repeat(5_000) to "lit",
        "[" + "**a ".repeat(2_000) + "www.example.com" + " a**".repeat(2_000) + "](https://example.org)" to "www.example.com",
        "![$inline](https://example.org/picture.png)" to "picture.png",
        "a " + "[".repeat(5_000) + "bracketed" + "]".repeat(5_000) to "bracketed",
    )

    @Test
    fun deeplyNestedContentRenders() = documents.forEach { (document, word) ->
        assertNotNull(scanContainerPrefix(document), "$word is not parsed")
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
            engine = JetBrainsMarkdownEngine(),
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
    fun streamingShowsThePlainSourceOnceTheParserFails() = runComposeUiTest {
        var parserCalls = 0
        // fails on the second chunk only, like a parser running out of memory
        val engine = object : MarkdownEngine {
            override fun parse(content: String) = error("not used")
            override fun openStream() = object : MarkdownStream {
                override fun append(chunk: String): MarkdownStream.Snapshot {
                    if (++parserCalls == 2) throw OutOfMemoryError()
                    return MarkdownStream.Snapshot(emptyList(), emptyList())
                }
            }
        }
        val streamed = StreamingMarkdownStateImpl(
            lookupLinks = true,
            engine = engine,
            referenceLinkHandler = ReferenceLinkHandlerImpl(),
        )
        val chunks = listOf("before\n\n", """C:\_tmp\*.txt &amp; a\\b""", "\n\nafter")
        runBlocking { chunks.forEach { streamed.append(it) } }
        val source = chunks.joinToString("")

        setContent {
            Markdown(streamingMarkdownState = streamed, colors = colors, typography = typography)
        }
        waitForIdle()
        assertEquals(2, parserCalls)
        assertEquals(source, streamed.content.toString())
        assertEquals(listOf(source), onRoot(useUnmergedTree = true).fetchSemanticsNode().texts())
    }

    @Test
    fun contentPastTheContainerPrefixLimitShowsItsSource() = runComposeUiTest {
        val source = ">".repeat(10_000) + """ C:\_tmp\*.txt &amp; a\\b"""
        val state = parseMarkdown(source)
        setContent {
            Markdown(state = state, colors = colors, typography = typography)
        }
        waitForIdle()
        assertEquals(listOf(source), onRoot(useUnmergedTree = true).fetchSemanticsNode().texts())
    }

    @Test
    fun capHoldsForCustomComponentsCallingMarkdownElement() = runComposeUiTest {
        val state = parseMarkdown(quotes)
        val seen = mutableSetOf<MarkdownNode>()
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
}
