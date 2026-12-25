package com.mikepenz.markdown.m2

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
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
}
