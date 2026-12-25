package com.mikepenz.markdown.commonmark

import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommonmarkMarkdownEngineTest {
    private val engine = CommonmarkMarkdownEngine()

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

    @Test
    fun formulasMatchTheDefaultEngine() {
        listOf(
            "a \$x^2\$ \$a*b*c\$ \$\\{1, 2\\}\$ b",
            "Pay \$100 **or** \$50, `\$x\$`",
            "\\\$1\$",
            "\$\$x\$\$\n\na \$\$x\$\$ b",
            "# \$x\$\n\n- \$\$x\$\$\n\n| a |\n|---|\n| \$x\$ |",
            // Not closed, so everything after them has to stay as it is
            "\$\$\$ a\n\n- b\n- **c**",
            "\$\$\na\n\n# b",
            "\\[a](b)\n\n# c",
            "> \$\$\n> a\n>\n> *b*",
            "\$\$a\n> \$\$ b\n\n*c*",
        ).forEach { assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it)) }
    }

    @Test
    fun formulaBlocks() {
        fun formula(end: Int, formula: String) = MarkdownNode.Paragraph(0, end, listOf(MarkdownNode.Math(0, end, formula, display = true)))
        assertEquals(listOf(formula(11, "x\n= y")), engine.parse("\$\$\nx\n= y\n\$\$").children)
        assertEquals(listOf(formula(7, "x"), MarkdownNode.Paragraph(8, 9, listOf(MarkdownNode.Text(8, 9, "b")))), engine.parse("\\[\nx\n\\]\nb").children)
        assertEquals(listOf(formula(7, "x"), MarkdownNode.Paragraph(8, 9, listOf(MarkdownNode.Text(8, 9, "b")))), engine.parse("\$\$\nx\n\$\$ b").children)
        // The formula on the first line is part of its paragraph, so the second line doesn't open another one
        assertEquals(MarkdownNode.Paragraph(12, 13, listOf(MarkdownNode.Text(12, 13, "c"))), engine.parse("\$\$a\$\$ b\n\$\$\n\nc").children.last())
    }

    @Test
    fun formulasInBackslashes() {
        val expected = listOf(MarkdownNode.Text(0, 2, "a "), MarkdownNode.Math(2, 7, "x", display = false), MarkdownNode.Text(7, 9, " b"))
        assertEquals(listOf(MarkdownNode.Paragraph(0, 9, expected)), engine.parse("a \\(x\\) b").children)
    }
}
