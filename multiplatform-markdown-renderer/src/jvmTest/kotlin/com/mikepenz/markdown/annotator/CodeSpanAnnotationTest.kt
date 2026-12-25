package com.mikepenz.markdown.annotator

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CodeSpanAnnotationTest {

    private fun ASTNode.firstTextBlock(): ASTNode? =
        if (type == MarkdownElementTypes.PARAGRAPH || type == GFMTokenTypes.CELL && parent?.type?.name == "ROW") this
        else children.firstNotNullOfOrNull { it.firstTextBlock() }

    /** Renders the first paragraph or body table cell of [markdown]. */
    private fun render(markdown: String, eolAsNewLine: Boolean = false): AnnotatedString {
        val tree = MarkdownParser(
            flavour = GFMFlavourDescriptor(),
            cancellationToken = CancellationToken.NonCancellable,
        ).buildMarkdownTreeFromString(markdown as CharSequence)
        return markdown.buildMarkdownAnnotatedString(
            textNode = tree.firstTextBlock()!!,
            style = TextStyle.Default,
            annotatorSettings = DefaultAnnotatorSettings(
                linkTextSpanStyle = TextLinkStyles(),
                codeSpanStyle = SpanStyle(),
                annotator = markdownAnnotator(markdownAnnotatorConfig(eolAsNewLine = eolAsNewLine)),
                highlightSpanStyle = SpanStyle(),
            ),
        )
    }

    /** A code span is padded with one space on each side. */
    private fun assertCode(expected: String, markdown: String, eolAsNewLine: Boolean = false) =
        assertEquals(" $expected ", render(markdown, eolAsNewLine).text, markdown)

    @Test
    fun contentIsLiteral() {
        listOf(
            "List<String>",
            "Vec<u8>",
            "<div>",
            """a\\b""",
            """a\*b""",
            """a\|b""",
            "&amp;",
            "a   b",
            "*e* ~~s~~ [l](u) \$x\$ ==h== <http://b.com> a@b.com",
        ).forEach { assertCode(it, "`$it`") }
        assertCode("a`b", "``a`b``")
    }

    @Test
    fun urlIsNotALink() {
        val result = render("`http://a.com`")
        assertEquals(" http://a.com ", result.text)
        assertTrue(result.getLinkAnnotations(0, result.length).isEmpty())
    }

    @Test
    fun wrappedLines() {
        listOf(
            "`a\nb`",
            "`a\r\nb`",
            "- `a\n  b`",
            "> `a\n> b`",
            "> `a\nb`",
            "> > `a\n> > b`",
            ">> `a\n>>   b`",
            "> - `a\n>   b`",
        ).forEach {
            assertCode("a b", it)
            assertCode("a\nb", it, eolAsNewLine = true)
        }
        // a `>` inside a line is code, not a quote marker
        assertCode("a >b c", "> `a >b\n> c`")
    }

    @Test
    fun escapedPipeInTableCell() {
        fun cell(source: String) = render("| h |\n|---|\n| $source |\n").text.trim()

        assertEquals("a|b", cell("""`a\|b`"""))
        assertEquals("a|b", cell("""**`a\|b`**"""))
        assertEquals("a|b", cell("""[`a\|b`](https://x)"""))
        assertEquals("List<T>|b", cell("""`List<T>\|b`"""))
        // an autolink next to the code span rebuilds only the autolink
        assertEquals("a|b  http://x.com", cell("""[`a\|b` http://x.com](u)"""))
    }

    @Test
    fun onePaddingSpaceIsStripped() {
        assertCode("`", "`` ` ``")
        assertCode("a", "` a `")
        assertCode(" a ", "`  a  `")
        assertCode("a", "`\na\n`")
        assertCode("a", "`\r\na\r\n`")
        assertCode("a", "`\r\na `")
        assertCode("a", "> ` a\n> `")
        // only spaces and line endings count, and a span of nothing else keeps them
        assertCode("\ta\t", "`\ta\t`")
        assertCode("  ", "`  `")
        // the space after the line ending is indentation, not content
        assertCode("  ", "` \n `")
    }
}
