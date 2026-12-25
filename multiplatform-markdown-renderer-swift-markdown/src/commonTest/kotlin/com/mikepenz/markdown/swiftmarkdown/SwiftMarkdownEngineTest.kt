package com.mikepenz.markdown.swiftmarkdown

import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.LinkTarget
import com.mikepenz.markdown.parser.MarkdownNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SwiftMarkdownEngineTest {
    private val engine = SwiftMarkdownEngine()

    @Test
    fun nodesMatchTheDefaultEngine() {
        val documents = listOf(
            "",
            "# \uD83D\uDE00 *a* b\n\nc\n===\n\n***",
            "# a #\nb",
            "a \\* &amp;   b\n**c** ~~d~~ `e`  \nf\\\ng <b>h</b>",
            "a *b\nc* d\ne",
            "> a\n> b\n>\n> > c\n\n> [!TIP]\n> d *e*  \n> f\n>\n> - g",
            "- a\n\n  3) b\n  4) c\n- [ ] d\n- [X] e\n-  g\n-",
            "```kt x\na\n\n  b\n```\n\n```\ne",
            "| a | b |\n|---|---|\n| `c` | *e* |\n| f |\n| `g` | i | j |",
            "[a *b*](u \"t\") ![i *j* k](u)\n<http://m.n> <q@r.s>",
            "<div>\na\n</div>",
        )
        documents.forEach { assertEquals(JetBrainsMarkdownEngine().parse(it), engine.parse(it)) }
    }

    /** The parser expects as many markers in each line as in the first one. */
    @Test
    fun linesWithOtherMarkers() {
        val source = "> a\n>   *b*\n*c*"
        val styles = engine.parse(source).children.single().children.single().children.filterIsInstance<MarkdownNode.Emphasis>()
        assertEquals(listOf("*b*", "*c*"), styles.map { source.substring(it.start, it.end) })
    }

    @Test
    fun windowsLineEndings() {
        val paragraph = MarkdownNode.Paragraph(0, 4, listOf(MarkdownNode.Text(0, 1, "a"), MarkdownNode.SoftBreak(2, 3), MarkdownNode.Text(3, 4, "b")))
        val last = MarkdownNode.Paragraph(8, 9, listOf(MarkdownNode.Text(8, 9, "c")))
        assertEquals(listOf(paragraph, last), engine.parse("a\r\nb\r\n\r\nc").children)
    }

    @Test
    fun referencesAreResolved() {
        val link = assertIs<MarkdownNode.Link>(engine.parse("[c][d]\n\n[d]: u").children.single().children.single())
        assertEquals(LinkTarget.Url("u"), link.target)
    }

    @Test
    fun singleTildesAreText() {
        val children = engine.parse("a ~b~").children.single().children
        assertEquals("a ~b~", children.joinToString("") { (it as MarkdownNode.Text).text })
    }

    @Test
    fun emojiSplitAcrossChunks() {
        val stream = engine.openStream()
        stream.append("a \uD83D")
        assertEquals(engine.parse("a \uD83D\uDE00 *b*").children, stream.append("\uDE00 *b*").tail)
    }

    @Test
    fun deepNestingIsShownAsSource() {
        val styles = "**a ".repeat(51) + "x" + " a**".repeat(51)
        assertEquals(JetBrainsMarkdownEngine().parse(styles), engine.parse(styles))

        // The parser is recursive, so these would overflow the stack of a background thread or, for the last two, any stack
        listOf(
            "*a ~~b ".repeat(2000) + "x" + " b~~ a*".repeat(2000),
            "> ".repeat(500) + "a",
            "*a ~~b ".repeat(100_000) + "x" + " b~~ a*".repeat(100_000),
            "> ".repeat(200_000) + "a",
        ).forEach { nested ->
            val levels = generateSequence<List<MarkdownNode>>(engine.parse(nested).children) { nodes -> nodes.flatMap { it.children }.ifEmpty { null } }
            assertTrue(levels.count() <= 103)
        }
    }
}
