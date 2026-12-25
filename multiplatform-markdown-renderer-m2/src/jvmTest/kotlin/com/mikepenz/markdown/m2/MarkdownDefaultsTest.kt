package com.mikepenz.markdown.m2

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import com.mikepenz.markdown.compose.components.CurrentComponentsBridge
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.model.parseMarkdown
import com.mikepenz.markdown.model.rememberMarkdownState
import com.mikepenz.markdown.model.rememberStreamingMarkdownState
import com.mikepenz.markdown.parser.MarkdownNode
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MarkdownDefaultsTest {
    /** A default `referenceLinkHandler` which is not remembered is new input on every recomposition. */
    @Test
    fun modifierChangeDoesNotShowLoadingAgain() = runComposeUiTest {
        // large enough that a re-parse could not finish before the loading slot gets composed
        val content = "Some **bold** text and a [link](https://example.com).\n\n".repeat(2000)
        var tick by mutableStateOf(0)
        var loadingCompositions = 0
        var parsed = false
        setContent {
            Markdown(
                content = content,
                modifier = Modifier.testTag("markdown$tick"),
                loading = { modifier ->
                    SideEffect { loadingCompositions++ }
                    Box(modifier)
                },
                success = { _, _, modifier ->
                    SideEffect { parsed = true }
                    Box(modifier)
                },
            )
        }
        waitUntil(timeoutMillis = 10_000) { parsed }
        val before = loadingCompositions

        tick = 1
        waitForIdle()

        onNodeWithTag("markdown1").assertExists()
        assertEquals(before, loadingCompositions)
    }

    @Test
    fun retainStateKeepsContentWhileNewContentIsParsed() = runComposeUiTest {
        val first = "Some **bold** text and a [link](https://example.com).\n\n".repeat(2000)
        var content by mutableStateOf(first)
        var loadingCompositions = 0
        var shown = ""
        setContent {
            Markdown(
                content = content,
                retainState = true,
                loading = { modifier ->
                    SideEffect { loadingCompositions++ }
                    Box(modifier)
                },
                success = { state, _, modifier ->
                    SideEffect { shown = state.content }
                    Box(modifier)
                },
            )
        }
        waitUntil(timeoutMillis = 10_000) { shown == first }
        val before = loadingCompositions

        val second = first + "More text."
        content = second
        waitUntil(timeoutMillis = 10_000) { shown == second }

        assertEquals(before, loadingCompositions)
    }

    @Test
    fun immediateAndLookupLinksArePassedOn() = runComposeUiTest {
        var loadingCompositions = 0
        var linksLookedUp: Boolean? = null
        setContent {
            Markdown(
                content = "Text",
                lookupLinks = false,
                immediate = true,
                loading = { modifier ->
                    SideEffect { loadingCompositions++ }
                    Box(modifier)
                },
                success = { state, _, modifier ->
                    SideEffect { linksLookedUp = state.linksLookedUp }
                    Box(modifier)
                },
            )
        }
        waitUntil(timeoutMillis = 10_000) { linksLookedUp != null }

        assertEquals(0, loadingCompositions)
        assertEquals(false, linksLookedUp)
    }

    @Test
    fun ownComponentsKeepTheMaterialCheckboxUnlessTheySetOne() = runComposeUiTest {
        var textCheckbox by mutableStateOf(false)
        val text: MarkdownComponent<MarkdownNode.ListItem> = { CurrentComponentsBridge.checkbox(it) }
        val changing = object : MarkdownComponents by markdownComponents() {
            override val checkbox: MarkdownComponent<MarkdownNode.ListItem> get() = if (textCheckbox) text else CurrentComponentsBridge.checkbox
        }
        val ownParagraph = markdownComponents(paragraph = {})
        setContent {
            val streaming = rememberStreamingMarkdownState()
            LaunchedEffect(streaming) { streaming.append("- [x] Done") }
            Column {
                Markdown(content = "- [x] Done", components = changing, immediate = true)
                Markdown(markdownState = rememberMarkdownState("- [x] Done", immediate = true), components = ownParagraph)
                Markdown(state = parseMarkdown("- [x] Done"), components = ownParagraph)
                Markdown(streamingMarkdownState = streaming, components = ownParagraph)
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(isToggleable()).fetchSemanticsNodes().size == 4 }

        textCheckbox = true

        onAllNodes(isToggleable()).assertCountEquals(3)
        onNodeWithText("[x]", substring = true).assertExists()
    }
}
