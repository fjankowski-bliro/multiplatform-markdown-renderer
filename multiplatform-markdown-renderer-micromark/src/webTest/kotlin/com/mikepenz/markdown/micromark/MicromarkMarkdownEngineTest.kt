package com.mikepenz.markdown.micromark

import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MicromarkMarkdownEngineTest {
    private val engine = MicromarkMarkdownEngine()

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
    fun definedReferencesAreNotResolved() {
        val markdown = "[c][d] [D][] ![k][d]\n\n[d]: u"
        assertEquals(JetBrainsMarkdownEngine().parse(markdown), engine.parse(markdown))
    }

    /** The parser returns these links and the texts next to them without a position. */
    @Test
    fun linksWithoutPosition() {
        fun link(start: Int, url: String, text: String) =
            MarkdownNode.Link(start, start + text.length, LinkTarget.Url(url), listOf(MarkdownNode.Text(start, start + text.length, text)))

        assertEquals(
            listOf(MarkdownNode.Text(0, 5, "[see "), link(5, "http://a.b", "http://a.b"), MarkdownNode.Text(15, 16, "]")),
            engine.parse("[see http://a.b]").children.single().children,
        )
        // The first text is different in the source
        assertEquals(
            listOf(MarkdownNode.Text(0, 7, "[& "), link(7, "mailto:b@c.d", "b@c.d"), MarkdownNode.Text(12, 15, "](e")),
            engine.parse("[&amp; b@c.d](e").children.single().children,
        )
    }

    @Test
    fun blocksDoNotOverlap() {
        val list = engine.parse("> - ```\n>   a\n> - b").children.single().children.single()
        val (first, second) = list.children
        assertEquals("> - ```\n>   a".length, first.end)
        assertEquals("> - ```\n>   a\n> ".length, second.start)
    }

    @Test
    fun deepNestingIsShownAsSource() {
        listOf("*a ~~b ".repeat(30) + "x" + " b~~ a*".repeat(30), "**a ".repeat(51) + "x" + " a**".repeat(51)).forEach {
            assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it))
        }
        val nested = "*a ~~b ".repeat(500) + "x" + " b~~ a*".repeat(500)
        val levels = generateSequence<List<MarkdownNode>>(engine.parse(nested).children) { nodes -> nodes.flatMap { it.children }.ifEmpty { null } }
        // The paragraph, 51 styles and the text in them
        assertTrue(levels.count() <= 53)
    }
}
