package com.mikepenz.markdown.compose.elements

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.compose.Markdown
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.DefaultMarkdownTypography
import org.intellij.markdown.MarkdownElementTypes
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MarkdownCodeTest {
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

    /** The code and language of every code block that gets rendered. */
    private fun render(markdown: String): List<Pair<String, String?>> {
        val rendered = linkedSetOf<Pair<String, String?>>()
        runComposeUiTest {
            setContent {
                Markdown(
                    markdown, colors, typography, immediate = true,
                    components = markdownComponents(
                        codeFence = { MarkdownCodeFence(it.content, it.node) { code, language, _ -> rendered += code to language } },
                        codeBlock = { MarkdownCodeBlock(it.content, it.node) { code, language, _ -> rendered += code to language } },
                        custom = { type, model ->
                            if (type == MarkdownElementTypes.HTML_BLOCK) {
                                MarkdownCodeBlock(model.content, model.node) { code, language, _ -> rendered += code to language }
                            }
                        },
                    ),
                )
            }
        }
        return rendered.toList()
    }

    @Test
    fun fence() {
        assertEquals(listOf("a\n\n  b" to "kotlin"), render("```kotlin\na\n\n  b\n```"))
        assertEquals(listOf("a" to null), render("```\n  a\n```"))
        assertEquals(listOf("" to null), render("```\n```"))
        assertEquals(listOf("\na\n" to "kt"), render("```kt\n\na\n\n```"))
    }

    @Test
    fun fenceInsideOtherBlocks() {
        assertEquals(listOf("a\n\n  b" to "kt"), render("> ```kt\n> a\n>\n>   b\n> ```"))
        assertEquals(listOf("a\n  b" to "kt"), render("- ```kt\n  a\n    b\n  ```"))
    }

    @Test
    fun fenceThatIsStillBeingWritten() {
        assertEquals(emptyList(), render("```"))
        assertEquals(emptyList(), render("```kt"))
        assertEquals(listOf("" to "kt"), render("```kt\n"))
        assertEquals(listOf("a\nb" to "kt"), render("```kt\na\nb"))
    }

    @Test
    fun indentedCode() {
        assertEquals(listOf("a\n  b" to null), render("    a\n      b"))
        assertEquals(listOf("a\nb" to null), render(">     a\n>     b"))
    }

    @Test
    fun codeBlockForOtherNodes() {
        assertEquals(listOf("<div>\n    a\n</div>" to null), render("<div>\n    a\n</div>"))
    }
}
