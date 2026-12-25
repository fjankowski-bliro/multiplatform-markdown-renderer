package com.mikepenz.markdown.annotator

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.compose.elements.collectImageNodes
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.parseMarkdown
import com.mikepenz.markdown.utils.MAX_CONTAINER_PREFIX_LENGTH
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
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
    fun mathAnnotatorsDoNotSeeThePlainSourceFallback() {
        val source = "Price list\n\n" + ">".repeat(MAX_CONTAINER_PREFIX_LENGTH + 1)
        val paragraph = assertIs<State.Success>(parseMarkdown(source)).node.children.single()
        val math = markdownAnnotator { _, child ->
            (child.type == GFMElementTypes.INLINE_MATH).also { if (it) append("formula") }
        }

        assertEquals(source, source.buildMarkdownAnnotatedString(paragraph, TextStyle.Default, settingsWith(math)).text)
    }

    @Test
    fun imagesPastTheCapAreNotCollected() {
        // image annotations are matched to these nodes by index, and the annotator emits none past the cap
        val markdown = "*a ".repeat(51) + "![a](deep.png)" + " a*".repeat(51) + " ![b](top.png)"
        val paragraph = assertIs<State.Success>(parseMarkdown(markdown)).node.children.single()

        assertEquals(listOf("![b](top.png)"), collectImageNodes(paragraph).map { it.getTextInNode(markdown).toString() })
    }

    @Test
    fun definitionInsideDeepQuoteIsFound() {
        val state = assertIs<State.Success>(parseMarkdown(">".repeat(190) + " [deep]: https://example.com"))

        assertEquals("https://example.com", state.referenceLinkHandler.find("[deep]"))
    }
}
