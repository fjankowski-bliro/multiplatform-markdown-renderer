package com.mikepenz.markdown.annotator

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import com.mikepenz.markdown.parser.MarkdownNode
import kotlin.test.Test
import kotlin.test.assertEquals

class BuildMarkdownAnnotatedStringTest {
    private val code = SpanStyle(Color.Green)
    private val highlight = SpanStyle(Color.Red)
    private val references = ReferenceLinkHandlerImpl().apply { store("[r]", "/r") }

    private fun build(markdown: String, annotator: MarkdownAnnotator = markdownAnnotator()) = markdown.buildMarkdownAnnotatedString(
        TextStyle.Default, DefaultAnnotatorSettings(TextLinkStyles(), code, annotator, references, null, highlight),
    )

    private fun AnnotatedString.styled(style: SpanStyle) = spanStyles.filter { it.item == style }.map { text.substring(it.start, it.end) }
    private fun links(markdown: String) = build(markdown).run {
        getLinkAnnotations(0, length).map { text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url }
    }

    @Test
    fun styles() {
        val text = build("a *b **c*** ~~d~~ ==e== `f`")
        assertEquals("a b c d e  f ", text.text)
        assertEquals(listOf("b c"), text.styled(SpanStyle(fontStyle = FontStyle.Italic)))
        assertEquals(listOf("c"), text.styled(SpanStyle(fontWeight = FontWeight.Bold)))
        assertEquals(listOf("d"), text.styled(SpanStyle(textDecoration = TextDecoration.LineThrough)))
        assertEquals(listOf("e"), text.styled(highlight))
        assertEquals(listOf(" f "), text.styled(code))
    }

    @Test
    fun textIsNotLost() {
        assertEquals("a & * ``  List<A> ", build("a &amp; \\* `` `List<A>`").text)
        assertEquals("a: b *", build("  a:   b   \\*  ").text)
        assertEquals("Pay \$100 and \$50", build("Pay \$100 and \$50").text)
    }

    @Test
    fun lineBreaks() {
        assertEquals("a b\nc\nd", build("a\n  b  \nc\\\nd").text)
        assertEquals("a\nb", build("a\nb", markdownAnnotator(markdownAnnotatorConfig(eolAsNewLine = true))).text)
    }

    @Test
    fun links() {
        assertEquals(listOf("a" to "u"), links("[a](u)"))
        assertEquals(listOf("http://a.b" to "http://a.b", "c@d.e" to "mailto:c@d.e"), links("http://a.b <c@d.e>"))
        assertEquals(listOf("http://a.b" to "u"), links("[http://a.b](u)"))
        assertEquals(emptyList(), links("[a]()"))
    }

    @Test
    fun references() {
        assertEquals(listOf("a" to "/r", "r" to "/r", "http://a.b" to "/r"), links("[a][r] [r] [http://a.b][r]"))
        // Undefined ones are shown as written, with working URLs
        assertEquals("[a][b] [b][] [http://a.b]", build("[a][b] [b][] [http://a.b]").text)
        assertEquals(listOf("http://a.b" to "http://a.b"), links("[http://a.b]"))
    }

    @Test
    fun images() {
        fun images(markdown: String) = build(markdown).run { getStringAnnotations(0, length).map { it.item } }
        assertEquals(listOf("MARKDOWN_IMAGE_URL_u", "MARKDOWN_IMAGE_URL_/r"), images("![a](u) ![a][r]"))
        assertEquals(emptyList(), images("![a][b]"))
        assertEquals(listOf("MARKDOWN_IMAGE_URL_u"), images("[![a](u)](v)"))
    }

    @Test
    fun annotatorCanStyleBetweenTags() {
        val underline = SpanStyle(textDecoration = TextDecoration.Underline)
        val annotator = markdownAnnotator { _, child ->
            when ((child as? MarkdownNode.HtmlInline)?.html) {
                "<u>" -> pushStyle(underline)
                "</u>" -> pop()
                else -> return@markdownAnnotator false
            }
            true
        }
        val text = build("a <u>b *c*</u> d", annotator)
        assertEquals("a b c d", text.text)
        assertEquals(listOf("b c"), text.styled(underline))
    }

    @Test
    fun annotatorReplacesNestedNodes() {
        val annotator = markdownAnnotator { content, child ->
            when (child) {
                is MarkdownNode.Strikethrough -> append("(${content.substring(child.start, child.end)})")
                is MarkdownNode.Text -> append(child.text.uppercase())
                else -> return@markdownAnnotator false
            }
            true
        }
        assertEquals("A B (~~c~~) D", build("a **b ~~c~~** [d](u)", annotator).text)
    }
}
