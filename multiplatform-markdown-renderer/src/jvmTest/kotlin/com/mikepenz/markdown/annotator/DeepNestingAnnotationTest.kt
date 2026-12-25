package com.mikepenz.markdown.annotator

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.parseMarkdown
import org.intellij.markdown.MarkdownElementTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DeepNestingAnnotationTest {

    private fun settingsWith(annotator: MarkdownAnnotator = markdownAnnotator()) = DefaultAnnotatorSettings(
        linkTextSpanStyle = TextLinkStyles(),
        codeSpanStyle = SpanStyle(),
        annotator = annotator,
        highlightSpanStyle = SpanStyle(),
    )

    private fun emphasis(depth: Int) = "*a ".repeat(depth) + "x" + " a*".repeat(depth)

    private fun render(markdown: String, settings: AnnotatorSettings = settingsWith()): String =
        markdown.buildMarkdownAnnotatedString(style = TextStyle.Default, annotatorSettings = settings).text

    @Test
    fun nestingBelowTheCapIsRendered() {
        assertEquals("a ".repeat(10) + "x" + " a".repeat(10), render(emphasis(10)))
    }

    @Test
    fun nestingPastTheCapKeepsItsSource() {
        val text = render(emphasis(10_000))

        assertTrue(text.startsWith("a a "))
        assertTrue("*a *a x a* a*" in text)
    }

    @Test
    fun capHoldsForAnnotatorsWhichRecurse() {
        lateinit var recursing: AnnotatorSettings
        recursing = settingsWith(
            markdownAnnotator { content, child ->
                val emphasis = child.type == MarkdownElementTypes.EMPH
                if (emphasis) buildMarkdownAnnotatedString(content, child, recursing)
                emphasis
            }
        )

        assertTrue("*a x a*" in render(emphasis(10_000), recursing))
    }

    @Test
    fun definitionInsideDeepQuoteIsFound() {
        val state = assertIs<State.Success>(parseMarkdown(">".repeat(10_000) + " [deep]: https://example.com"))

        assertEquals("https://example.com", state.referenceLinkHandler.find("[deep]"))
    }
}
