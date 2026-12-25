package com.mikepenz.markdown.parser

import com.mikepenz.markdown.model.MarkdownAlertType
import com.mikepenz.markdown.parser.LinkTarget.Reference
import com.mikepenz.markdown.parser.LinkTarget.Url
import com.mikepenz.markdown.parser.MarkdownNode.*
import org.intellij.markdown.IElementType
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.sequentialparsers.SequentialParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParserManager
import org.intellij.markdown.parser.sequentialparsers.TokensCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class JetBrainsMarkdownEngineTest {
    private val engine = JetBrainsMarkdownEngine()

    private fun blocks(markdown: String) = engine.parse(markdown).children
    private inline fun <reified T : Block> block(markdown: String): T = assertIs<T>(blocks(markdown).single())
    private fun inlines(markdown: String) = block<Paragraph>(markdown).children
    private fun paragraph(start: Int, text: String) = Paragraph(start, start + text.length, listOf(Text(start, start + text.length, text)))

    @Test
    fun emptyDocument() {
        assertEquals(Document(0, 0, emptyList()), engine.parse(""))
    }

    @Test
    fun headings() {
        assertEquals(Heading(0, 7, 2, listOf(Text(3, 4, "A"))), block("## A ##"))
        assertEquals(Heading(0, 5, 1, listOf(Text(0, 1, "A")), setext = true), block("A\n==="))
        assertEquals(Heading(0, 1, 1, emptyList()), block("#"))
    }

    @Test
    fun blocksEndBeforeTheirLineBreak() {
        // Including the code block without a closing fence, whose line break the parser counts as content
        assertEquals(listOf(0 to 1, 4 to 7, 8 to 13), blocks("a\n\n\n***\n```\nb\n").map { it.start to it.end })
    }

    @Test
    fun linesOfAParagraphAreTrimmed() {
        assertEquals(
            listOf(
                Text(0, 1, "a"), SoftBreak(2, 3), Text(4, 5, "b"), HardBreak(5, 7),
                Text(8, 9, "c"), HardBreak(9, 10), Text(11, 12, "d"),
            ),
            inlines("a \n b  \nc\\\nd"),
        )
    }

    @Test
    fun escapesAndEntitiesAreResolved() {
        val text = assertIs<Text>(inlines("\\* &amp; &#128512; &#xFFFFFFFF; &nope; \\&amp;").single()).text
        assertEquals("* & \uD83D\uDE00 &#xFFFFFFFF; &nope; &amp;", text)
    }

    @Test
    fun styles() {
        assertEquals(listOf(Emphasis(0, 7, listOf(Strong(1, 6, listOf(Text(3, 4, "a")))))), inlines("***a***"))
        assertEquals(
            listOf(Strikethrough(0, 5, listOf(Text(2, 3, "a"))), Text(5, 6, " "), Highlight(6, 11, listOf(Text(8, 9, "b")))),
            inlines("~~a~~ ==b=="),
        )
    }

    @Test
    fun codeSpansAreLiteral() {
        fun code(markdown: String) = assertIs<CodeSpan>(inlines(markdown).single()).code
        assertEquals("List<A> \\* &amp;", code("`List<A> \\* &amp;`"))
        assertEquals("`a`", code("`` `a` ``"))
        assertEquals("a\nb", code("`a\nb`"))
    }

    @Test
    fun fencedCode() {
        assertEquals(FencedCode(0, 25, "kotlin title", "a\n\n b"), block("```kotlin title\na\n\n b\n```"))
        assertEquals(FencedCode(0, 7, null, ""), block("```\n```"))
        assertEquals("a\n  b", block<FencedCode>("  ```\n  a\n    b\n  ```").code)
    }

    @Test
    fun codeInContainersHasNoContainerSyntax() {
        val quote = block<BlockQuote>("> ```\n> a\n>\n>   b\n> ```")
        assertEquals("a\n\n  b", assertIs<FencedCode>(quote.children.single()).code)
        val list = block<BulletList>("- a\n\n  ```\n  b\n    c\n  ```\n\n      d\n       e")
        val (_, fenced, indented) = list.children.single().children
        assertEquals("b\n  c", assertIs<FencedCode>(fenced).code)
        assertEquals("d\n e", assertIs<IndentedCode>(indented).code)
    }

    @Test
    fun indentedCode() {
        assertEquals(IndentedCode(0, 17, "a\n\n  b\nc"), block("    a\n\n      b\n\tc"))
    }

    @Test
    fun windowsLineBreaks() {
        assertEquals("a\nb", block<FencedCode>("```\r\na\r\nb\r\n```").code)
        assertEquals("a\nb", block<IndentedCode>("    a\r\n    b\r\n").code)
        assertEquals(listOf(Text(0, 1, "a"), SoftBreak(2, 3), Text(3, 4, "b")), inlines("a\r\nb"))
    }

    @Test
    fun lists() {
        assertEquals(
            BulletList(
                0, 20,
                listOf(
                    ListItem(0, 10, "-", null, listOf(paragraph(2, "a"), OrderedList(6, 10, 1, listOf(ListItem(6, 10, "1)", null, listOf(paragraph(9, "c"))))))),
                    ListItem(11, 18, "-", true, listOf(paragraph(17, "b"))),
                    ListItem(19, 20, "-", null, emptyList()),
                ),
            ),
            block("- a\n  1) c\n- [x] b\n-"),
        )
        assertEquals(3, block<OrderedList>("3) a\n9) b").firstNumber)
        assertEquals(listOf(false, true), block<BulletList>("- [ ] a\n- [X] b").children.map { it.checked })
    }

    @Test
    fun quotesAndAlerts() {
        assertEquals(BlockQuote(0, 11, listOf(paragraph(2, "a"), BlockQuote(8, 11, listOf(paragraph(10, "b"))))), block("> a\n>\n> > b"))
        assertEquals(Alert(0, 12, MarkdownAlertType.TIP, listOf(paragraph(11, "a"))), block("> [!TIP]\n> a"))
    }

    @Test
    fun tables() {
        fun cell(start: Int, end: Int, vararg children: Inline) = TableCell(start, end, children.toList())
        assertEquals(
            Table(
                0, 31,
                header = TableRow(0, 9, listOf(cell(1, 4, Text(2, 3, "a")), cell(5, 8, Text(6, 7, "b")))),
                rows = listOf(TableRow(16, 31, listOf(cell(17, 23, Text(18, 22, "c|d")), cell(24, 30, CodeSpan(24, 30, "e|f"))))),
            ),
            block("| a | b |\n|-|-|\n| c\\|d |`e\\|f`|"),
        )
    }

    @Test
    fun shortTableRowsAreFilled() {
        val (first, second) = block<Table>("| a | b |\n|-|-|\n| c |\n| d | e | f |").rows
        assertEquals(listOf(TableCell(17, 20, listOf(Text(18, 19, "c"))), TableCell(21, 21, emptyList())), first.children)
        assertEquals(2, second.children.size)
    }

    @Test
    fun links() {
        assertEquals(Link(0, 6, Url("u"), listOf(Text(1, 2, "a"))), inlines("[a](u)").single())
        assertEquals(Url("x y"), assertIs<Link>(inlines("[a](<x y>)").single()).target)
        assertEquals(Url("http://a?b&c_"), assertIs<Link>(inlines("[a](http://a?b&amp;c\\_)").single()).target)
        assertEquals(Link(0, 10, Url("http://a.b"), listOf(Text(0, 10, "http://a.b"))), inlines("http://a.b").single())
        assertEquals(Link(0, 12, Url("http://a.b"), listOf(Text(1, 11, "http://a.b"))), inlines("<http://a.b>").single())
        assertEquals(Link(0, 7, Url("mailto:a@b.c"), listOf(Text(1, 6, "a@b.c"))), inlines("<a@b.c>").single())
    }

    @Test
    fun linksDoNotContainLinks() {
        fun text(markdown: String) = assertIs<Text>(assertIs<Link>(inlines(markdown).single()).children.single()).text
        assertEquals("http://a.b c", text("[http://a.b c](u)"))
        assertEquals("a@b.c", text("[<a@b.c>](u)"))
        assertEquals("see [1]", text("[see [1]](u)"))
    }

    @Test
    fun referencesAreNotLookedUp() {
        assertEquals(Link(0, 6, Reference("b"), listOf(Text(1, 2, "a"))), inlines("[a][b]").single())
        assertEquals(Link(0, 3, Reference("b"), listOf(Text(1, 2, "b"))), inlines("[b]").single())
        assertEquals(LinkDefinition(0, 10, "b", "u"), block("[b]: u 'T'"))
    }

    @Test
    fun images() {
        assertEquals(Image(0, 11, Url("u"), "a b"), inlines("![a *b*](u)").single())
        assertEquals(Image(0, 6, Url("u"), null), inlines("![](u)").single())
        assertEquals(Image(0, 7, Reference("b"), "a"), inlines("![a][b]").single())
    }

    @Test
    fun mathAndHtml() {
        assertEquals(listOf(Math(0, 3, "a", display = false), Text(3, 4, " "), Math(4, 9, "b", display = true)), inlines("\$a\$ \$\$b\$\$"))
        assertEquals(listOf(HtmlInline(0, 3, "<b>"), Text(3, 4, "a"), HtmlInline(4, 8, "</b>")), inlines("<b>a</b>"))
        assertEquals("<div>\na", assertIs<HtmlBlock>(block<BlockQuote>("> <div>\n> a").children.single()).html)
    }

    @Test
    fun elementsOfCustomFlavoursAreKept() {
        val type = IElementType("CUSTOM")
        val wrapEverything = object : SequentialParser {
            override fun parse(tokens: TokensCache, rangesToGlue: List<IntRange>) = SequentialParser.ParsingResultBuilder()
                .withNodes(rangesToGlue.map { SequentialParser.Node(it.first..it.last, type) })
        }
        val flavour = object : GFMFlavourDescriptor() {
            override val sequentialParserManager = object : SequentialParserManager() {
                override fun getParserSequence() = listOf(wrapEverything)
            }
        }
        val paragraph = assertIs<Paragraph>(JetBrainsMarkdownEngine(flavour).parse("a").children.single())
        assertEquals(listOf<Inline>(JetBrainsInline(0, 1, type, listOf(Text(0, 1, "a")))), paragraph.children)
    }

    @Test
    fun streamMatchesParsingAtOnce() {
        val markdown = "# A\n\na *b*\nc\n\n- d\n  - [x] e\n\n> [!NOTE]\n> f\n\n```kt\ng\n```\n\n| h |\n|---|\n| i |\n\n[j][k]\n\n[k]: l\n"
        val stream = engine.openStream()
        var stable = emptyList<Block>()
        markdown.forEachIndexed { index, char ->
            val snapshot = stream.append(char.toString())
            assertEquals(blocks(markdown.take(index + 1)), snapshot.stable + snapshot.tail)
            stable.forEachIndexed { i, block -> assertSame(block, snapshot.stable[i]) }
            stable = snapshot.stable
        }
        assertTrue(stable.isNotEmpty())
    }

    @Test
    fun streamParsesEverythingAgainByDefault() {
        val engineWithoutStream = object : MarkdownEngine {
            override fun parse(content: String) = engine.parse(content)
        }
        val stream = engineWithoutStream.openStream()
        assertEquals(MarkdownStream.Snapshot(emptyList(), blocks("# A\n\n*b")), stream.append("# A\n\n*b"))
        assertEquals(MarkdownStream.Snapshot(emptyList(), blocks("# A\n\n*b*")), stream.append("*"))
    }
}
