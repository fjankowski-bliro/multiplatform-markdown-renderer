package com.mikepenz.markdown.commonmarkjava

import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommonmarkJavaMarkdownEngineTest {
    private val engine = CommonmarkJavaMarkdownEngine()

    @Test
    fun nodesMatchTheDefaultEngine() {
        val documents = listOf(
            "",
            "# \uD83D\uDE00 *a* b\n\nc\n===\n\n***",
            "a \\* &amp;   b\n**c** ~~d~~ `e`  \nf\\\ng <b>h</b>",
            "> a\n> b\n>\n> > c\n\n> [!TIP]\n> d *e*  \n> f\n>\n> - g",
            "- a\n\n  3) b\n  4) c\n- [ ] d\n- [X] e\n-  g\n-",
            "```kt\na\n\n  b\n```\n\n    c\n      d\n\n```\ne",
            "| a | b |\n|---|---|\n| `c` | *e* |\n| f |\n| `g` | i | j |",
            "[a *b*](u \"t\") ![i *j* k](u)\n<http://m.n> http://o.p <q@r.s>",
            "[http://a.b](http://a.b) **http://c.d** (http://e.f/g_h_i(j)). http://k.l/?m=n&o",
            "<div>\na\n</div>",
        )
        documents.forEach { assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it)) }
    }

    /** The parser removes the backslash first, so the positions after it are off by one. */
    @Test
    fun escapedPipes() {
        val table = engine.parse("| a |\n|---|\n| `b\\|c` |").children.single() as MarkdownNode.Table
        assertEquals("b|c", (table.rows.single().children.single().children.single() as MarkdownNode.CodeSpan).code)
    }

    /** The default engine doesn't recognize blank lines here. */
    @Test
    fun windowsLineEndings() {
        val paragraph = MarkdownNode.Paragraph(0, 4, listOf(MarkdownNode.Text(0, 1, "a"), MarkdownNode.SoftBreak(2, 3), MarkdownNode.Text(3, 4, "b")))
        val quoted = MarkdownNode.Paragraph(10, 16, listOf(MarkdownNode.Text(10, 11, "c"), MarkdownNode.SoftBreak(12, 13), MarkdownNode.Text(15, 16, "d")))
        assertEquals(listOf(paragraph, MarkdownNode.BlockQuote(8, 16, listOf(quoted))), engine.parse("a\r\nb\r\n\r\n> c\r\n> d").children)
    }

    @Test
    fun lineBreakAtTheStart() {
        val children = listOf(MarkdownNode.HardBreak(3, 4), MarkdownNode.Text(5, 6, "b"))
        assertEquals(MarkdownNode.Paragraph(3, 6, children), engine.parse("a\n\n\\\nb").children.last())
    }

    @Test
    fun referencesAreNotResolved() {
        listOf("[c][d] [e][] [f] ![k][l] [n\\*][o&amp;]\n\n[d]: u", "- [x] [a]").forEach {
            assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it))
        }
    }

    @Test
    fun highlights() {
        listOf("a ==b *c*== d", "=a= ===b=== == c == ==d=e==").forEach { assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it)) }
    }

    @Test
    fun deepNestingIsShownAsSource() {
        listOf("*a ~~b ".repeat(30) + "x" + " b~~ a*".repeat(30), "**a ".repeat(51) + "x" + " a**".repeat(51)).forEach {
            assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it))
        }
        val nested = "*a ~~b ".repeat(5000) + "x" + " b~~ a*".repeat(5000)
        val levels = generateSequence<List<MarkdownNode>>(engine.parse(nested).children) { nodes -> nodes.flatMap { it.children }.ifEmpty { null } }
        // The paragraph, 51 styles and the text in them
        assertTrue(levels.count() <= 53)
    }
}
