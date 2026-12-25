package com.mikepenz.markdown.parser

import com.mikepenz.markdown.model.MarkdownAlertType
import org.intellij.markdown.MarkdownElementTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MovedByTest {
    private val content = """
        # Title

        Setext
        ---

        a **b** *c* ~~d~~ ==e== `f` [g](u) ![h](v) ${'$'}i${'$'} <b>\
        j
        k http://l.m

        | a | b |
        |---|---|
        |  | 2 |
        ||x|

        - [x] one
          1. two

        > quote

        > [!NOTE]
        > alert

        ```kt
        code
        ```

            code

        ***

        <div>
        </div>

        [n]: o
    """.trimIndent()

    private fun MarkdownNode.all(): List<MarkdownNode> = listOf(this) + children.flatMap { it.all() }

    /** Offsets into the text of the block have to find the same source as offsets into the document. */
    @Test
    fun movedNodesPointToTheSameText() {
        val type = MarkdownElementTypes.PARAGRAPH
        val custom = JetBrainsBlock(0, 7, type, listOf(JetBrainsInline(2, 7, type, listOf(MarkdownNode.Text(2, 7, "Title")))))
        val blocks = JetBrainsMarkdownEngine().parse(content).children + custom
        blocks.forEach { block ->
            val text = content.substring(block.start, block.end)
            val moved = block.movedBy(-block.start)

            assertEquals(0, moved.start)
            assertEquals(block.all().map { content.substring(it.start, it.end) }, moved.all().map { text.substring(it.start, it.end) })
            assertEquals(block, moved.movedBy(block.start))
        }
        // every type is part of the content
        assertEquals(29, blocks.flatMap { it.all() }.map { it::class }.toSet().size)
        assertTrue(blocks.any { it is MarkdownNode.Alert && it.type == MarkdownAlertType.NOTE })
    }
}
