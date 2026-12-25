package com.mikepenz.markdown.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.DefaultMarkdownTypography
import com.mikepenz.markdown.model.MarkdownState
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.rememberMarkdownState
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MarkdownStateUiTest {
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
                colors = colors,
                typography = typography,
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
    fun newContentDoesNotResolveDefinitionsOfTheOldContent() = runComposeUiTest {
        var content by mutableStateOf("[docs]\n\n[docs]: https://example.com")
        var success: State.Success? = null
        setContent {
            Markdown(
                content = content,
                colors = colors,
                typography = typography,
                success = { state, _, modifier ->
                    SideEffect { success = state }
                    Box(modifier)
                },
            )
        }
        waitUntil(timeoutMillis = 5_000) { success?.content == content }
        assertEquals("https://example.com", success?.referenceLinkHandler?.find("[docs]"))

        content = "Array [docs] here, no definition"
        waitUntil(timeoutMillis = 5_000) { success?.content == content }
        assertEquals("", success?.referenceLinkHandler?.find("[docs]"))
    }

    @Test
    fun keyChangeShowsLoadingAndCancelsTheRunningBlock() = runComposeUiTest {
        var key by mutableStateOf(0)
        lateinit var markdownState: MarkdownState
        setContent {
            markdownState = rememberMarkdownState(key) {
                when (key) {
                    0 -> "first"
                    1 -> awaitCancellation()
                    else -> "third"
                }
            }
        }
        fun content() = (markdownState.state.value as? State.Success)?.content
        waitUntil(timeoutMillis = 5_000) { content() == "first" }

        key = 1
        waitUntil(timeoutMillis = 5_000) { markdownState.state.value is State.Loading }

        key = 2
        waitUntil(timeoutMillis = 5_000) { content() == "third" }
    }

    @Test
    fun exceptionFromBlockBecomesErrorState() = runComposeUiTest {
        lateinit var markdownState: MarkdownState
        setContent { markdownState = rememberMarkdownState { error("boom") } }

        waitUntil(timeoutMillis = 5_000) { markdownState.state.value is State.Error }
    }

    @Test
    fun timeoutInsideBlockBecomesErrorState() = runComposeUiTest {
        lateinit var markdownState: MarkdownState
        setContent { markdownState = rememberMarkdownState { withTimeout(0) { "" } } }

        waitUntil(timeoutMillis = 5_000) { markdownState.state.value is State.Error }
    }
}
