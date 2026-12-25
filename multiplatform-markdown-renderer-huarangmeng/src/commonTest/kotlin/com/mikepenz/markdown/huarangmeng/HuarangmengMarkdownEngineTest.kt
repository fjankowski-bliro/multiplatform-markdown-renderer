package com.mikepenz.markdown.huarangmeng

import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HuarangmengMarkdownEngineTest {
    private val engine = HuarangmengMarkdownEngine()

    @Test
    fun nodesMatchTheDefaultEngine() {
        val documents = listOf(
            "",
            "# \uD83D\uDE00 *a* b\n\nc\n===\n\n***",
            "a \\* &amp;   b\n**c** ~~d~~ `e`  \nf\\\ng <b>h</b>",
            "> a\n> b\n>\n> > c\n\n> [!TIP]\n> d *e*  \n> f\n>\n> - g",
            "- a\n\n  3) b\n  4) c\n- [ ] d\n- [X] e\n-  g\n-",
            "```kt\na\n\n  b\n```\n\n    c\n      d\n\n```\ne",
            "| a | b |\n|---|---|\n| `c` | *e* |\n| f |\n| `g\\|h` | i | j |",
            "[a *b*](u \"t\") ![i *j* k](u)\n<http://m.n> http://o.p <q@r.s>",
            "[http://a.b](http://a.b) **http://c.d** (http://e.f/g_h_i(j)). http://k.l/?m=n&o",
            "<div>\na\n</div>",
        )
        documents.forEach { assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it)) }
    }

    /** The default engine doesn't recognize blank lines here. */
    @Test
    fun windowsLineEndings() {
        val paragraph = MarkdownNode.Paragraph(0, 4, listOf(MarkdownNode.Text(0, 1, "a"), MarkdownNode.SoftBreak(2, 3), MarkdownNode.Text(3, 4, "b")))
        val quoted = MarkdownNode.Paragraph(10, 16, listOf(MarkdownNode.Text(10, 11, "c"), MarkdownNode.SoftBreak(12, 13), MarkdownNode.Text(15, 16, "d")))
        assertEquals(listOf(paragraph, MarkdownNode.BlockQuote(8, 16, listOf(quoted))), engine.parse("a\r\nb\r\n\r\n> c\r\n> d").children)
    }

    @Test
    fun referencesAreResolved() {
        val document = engine.parse("> [!NOTE]\n> [a] [b]\n\n[a]: /u\nc")
        val alert = document.children[0] as MarkdownNode.Alert
        val link = MarkdownNode.Link(12, 15, LinkTarget.Url("/u"), listOf(MarkdownNode.Text(13, 14, "a")))
        assertEquals(listOf(link, MarkdownNode.Text(15, 19, " [b]")), alert.children.single().children)
        // The parser returns them in another order, and with the same lines for both
        assertEquals(listOf(MarkdownNode.LinkDefinition(21, 28, "a", "/u"), MarkdownNode.Paragraph(29, 30, listOf(MarkdownNode.Text(29, 30, "c")))), document.children.drop(1))
    }

    /** Positions are the keys of lazy lists, which can't have duplicates. */
    @Test
    fun definitionsWithinOtherBlocksAreLeftOut() {
        assertEquals(listOf(MarkdownNode.BlockQuote(0, 9, emptyList())), engine.parse("> [a]: /u").children)
    }

    @Test
    fun streamMatchesParsingAtOnce() {
        val markdown = "# A\n\na *b*\nc\n\n- d\n  - [x] e\n\n> [!NOTE]\n> f [k]\n\n```kt\ng\n```\n\n| h |\n|---|\n| i |\n\n[j][k]\n\n[k]: /lm\n"
        val stream = engine.openStream()
        val snapshot = markdown.map { stream.append(it.toString()) }.last()
        assertEquals(engine.parse(markdown).children, snapshot.stable + snapshot.tail)
    }

    @Test
    fun streamReusesFinishedBlocks() {
        val stream = engine.openStream()
        val first = stream.append("# a\n\nb **c")
        assertEquals("c", ((first.tail[1].children[1] as MarkdownNode.Strong).children.single() as MarkdownNode.Text).text)
        assertSame(first.tail[0], stream.append("** d").tail[0])
    }

    /** The parser closes code that isn't finished yet, so the closing backticks can be missing or have another length. */
    @Test
    fun unfinishedCodeInStream() {
        for (markdown in listOf("a ``b` c", "``a`", "`a``", "- ```a`` b", "``a ` b``` c``")) {
            val stream = engine.openStream()
            val blocks = markdown.map { stream.append(it.toString()) }.last().tail
            assertEquals(markdown.length, blocks.last().end, markdown)
        }
    }

    @Test
    fun streamHasNoAddedMarkers() {
        for (markdown in listOf("a $5", "a == b", "c++", "2^10", "a [b", "a](b[*", "![a", "**a** *")) {
            assertEquals(engine.parse(markdown).children, engine.openStream().append(markdown).tail)
        }
    }

    /** The first lines of the quote are a heading or a table, but not an alert. */
    @Test
    fun alertWithoutParagraph() {
        assertIs<MarkdownNode.Alert>(engine.parse("> [!TIP]\n==").children.single())
        assertIs<MarkdownNode.Alert>(engine.parse("> [!TIP]\n| | a\nb\n|-|-|").children.first())
    }

    @Test
    fun deepNestingIsShownAsSource() {
        fun nested(levels: Int) = "*a ~~b ".repeat(levels / 2) + "x" + " b~~ a*".repeat(levels / 2)
        fun plain(text: String) = listOf(MarkdownNode.Text(0, text.length, text))

        assertEquals(JetBrainsMarkdownEngine().parse(nested(50)), engine.parse(nested(50)))
        for (levels in listOf(52, 200, 10_000)) {
            assertEquals(plain(nested(levels)), engine.parse(nested(levels)).children.single().children)
            assertEquals(plain(nested(levels)), engine.openStream().append(nested(levels)).tail.single().children)
        }
    }

    @Test
    fun textThatWouldOverflowTheParserIsPlain() {
        fun plain(text: String) = listOf(MarkdownNode.Paragraph(0, text.length, listOf(MarkdownNode.Text(0, text.length, text))))
        // The last ones hide what is nested between elements that look simple
        listOf("*a ", "~~a ", "![a", "*a\\* ", "*a `b* c` ", "*a [b* ](u) ").forEach {
            val text = it.repeat(5000)
            assertEquals(plain(text), engine.parse(text).children, it)
            val stream = engine.openStream()
            assertEquals(plain(text), text.chunked(1000).map(stream::append).last().tail, it)
        }
    }

    @Test
    fun longTextsKeepTheirStyles() {
        val lines = listOf("**a** b, *c d*: snake_case ~~e~~ 2 * 3", "| **a** | _b_ |", "- **a:** b", "a **b\nc**\n", "a **b\nc**\r\n\r")
        lines.forEach { line ->
            val text = "$line\n".repeat(600)
            assertTrue(engine.parse(text).children.singleOrNull()?.children?.singleOrNull() !is MarkdownNode.Text, line)
        }
    }
}
