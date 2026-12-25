package com.mikepenz.markdown.code

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownPadding
import com.mikepenz.markdown.compose.elements.MarkdownHighlightedCode
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.model.markdownPadding
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxThemes
import kotlin.test.Test
import kotlin.time.measureTime

@OptIn(ExperimentalTestApi::class)
class HighlightedCodeTest {
    private val colors = DefaultMarkdownColors(
        text = Color.Black,
        codeBackground = Color.White,
        inlineCodeBackground = Color.White,
        dividerColor = Color.Gray,
        tableBackground = Color.White,
        highlightText = Color.Black,
        highlightBackground = Color.Yellow,
    )

    @Test
    fun themeChangeHighlightsAgain() = runComposeUiTest {
        val code = "val answer = \"text\" // comment"
        var dark by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(
                LocalMarkdownColors provides colors,
                LocalMarkdownDimens provides markdownDimens(),
                LocalMarkdownPadding provides markdownPadding(),
            ) {
                MarkdownHighlightedCode(
                    code = code,
                    language = "kotlin",
                    style = TextStyle.Default,
                    highlightsBuilder = Highlights.Builder().theme(SyntaxThemes.default(darkMode = dark)),
                )
            }
        }

        fun highlighted() = onNodeWithText(code).fetchSemanticsNode().config[SemanticsProperties.Text].single().spanStyles
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(code)).fetchSemanticsNodes().isNotEmpty() && highlighted().isNotEmpty() }
        val light = highlighted()

        dark = true
        waitUntil(timeoutMillis = 5_000) { highlighted() != light }
    }

    @Test
    fun aSlowRunForOlderCodeDoesNotReplaceNewerCode() = runComposeUiTest {
        val old = "val a = \"text\" // comment\n".repeat(2_000)
        val builder = Highlights.Builder()
        // how long the run for the old code takes, to know when it has to be over
        val oldRun = measureTime { builder.code(old).language(SyntaxLanguage.KOTLIN).build().getHighlights() }
        var code by mutableStateOf(old)
        setContent {
            CompositionLocalProvider(
                LocalMarkdownColors provides colors,
                LocalMarkdownDimens provides markdownDimens(),
                LocalMarkdownPadding provides markdownPadding(),
            ) {
                MarkdownHighlightedCode(code = code, language = "kotlin", style = TextStyle.Default, highlightsBuilder = builder)
            }
        }
        waitForIdle()

        code = "val b = 2"
        waitForIdle()
        Thread.sleep(oldRun.inWholeMilliseconds * 2 + 500)
        waitForIdle()
        onNodeWithText("val b = 2").assertExists()
    }
}
