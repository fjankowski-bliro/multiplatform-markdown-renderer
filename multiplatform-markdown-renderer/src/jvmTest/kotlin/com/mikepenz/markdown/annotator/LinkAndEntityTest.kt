package com.mikepenz.markdown.annotator

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.parseMarkdown
import com.mikepenz.markdown.utils.MARKDOWN_TAG_IMAGE_URL
import kotlin.test.Test
import kotlin.test.assertEquals

class LinkAndEntityTest {

    private fun render(markdown: String): AnnotatedString {
        val referenceLinkHandler = ReferenceLinkHandlerImpl()
        val state = parseMarkdown(markdown, referenceLinkHandler = referenceLinkHandler) as State.Success
        return markdown.buildMarkdownAnnotatedString(
            textNode = state.node.children.last(),
            style = TextStyle.Default,
            annotatorSettings = DefaultAnnotatorSettings(
                linkTextSpanStyle = TextLinkStyles(),
                codeSpanStyle = SpanStyle(),
                annotator = markdownAnnotator(),
                referenceLinkHandler = referenceLinkHandler,
                highlightSpanStyle = SpanStyle(),
            ),
        )
    }

    private fun AnnotatedString.urls() = getLinkAnnotations(0, length).map { (it.item as LinkAnnotation.Url).url }

    @Test
    fun angleBracketDestinationsAreLinksAndImages() {
        assertEquals(listOf("http://x.com"), render("[a](<http://x.com>)").urls())
        assertEquals(listOf("my file.md"), render("[a](<my file.md>)").urls())
        assertEquals(listOf("http://x.com"), render("[x]: <http://x.com>\n\n[x]").urls())
        val image = render("![i](<http://x.com/a.png>)")
        assertEquals("${MARKDOWN_TAG_IMAGE_URL}_http://x.com/a.png", image.getStringAnnotations(0, image.length).single().item)
    }

    @Test
    fun emptyAngleBracketImageDestinationIsNoImage() {
        // an empty alternate text of inline content throws
        assertEquals("", render("![a](<>)").text)
        assertEquals("x  y", render("x ![a](<> \"t\") y").text)
    }

    @Test
    fun wwwAutoLinkOpensWithAScheme() {
        val text = render("www.example.com")
        assertEquals("www.example.com", text.text)
        assertEquals(listOf("http://www.example.com"), text.urls())
    }

    @Test
    fun entitiesAreDecodedInTextAndDestinationsButNotInCode() {
        assertEquals("a & © \uD83D\uDE00 A &amp;  &amp; ", render("a &amp; &copy; &#128512; &#x41; \\&amp; `&amp;`").text)
        assertEquals("&#99999999; &#xFFFFFFFF; &#0; &#xD800; &nope;", render("&#99999999; &#xFFFFFFFF; &#0; &#xD800; &nope;").text)
        assertEquals(listOf("http://x.com?a=1&b=2"), render("[b](http://x.com?a=1&amp;b=2)").urls())
        assertEquals(listOf("http://x.com?a&b"), render("<http://x.com?a&amp;b>").urls())
        assertEquals(listOf("http://x.com?a&b"), render("[x]: http://x.com?a&amp;b\n\n[x]").urls())
    }
}
