package com.mikepenz.markdown.utils

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.CompositeASTNode
import org.intellij.markdown.ast.LeafASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StreamingContentTest {
    @Test
    fun appendOnlyTextGrowsAndStaysWithinItsLength() {
        val text = AppendOnlyText()
        val expected = StringBuilder()

        repeat(100) {
            text.append("chunk $it ")
            expected.append("chunk $it ")
        }

        assertEquals(expected.toString(), text.toString())
        assertEquals(expected.length, text.length)
        assertEquals(expected[20], text[20])
        assertEquals(expected.substring(5, 40), text.subSequence(5, 40).toString())
        assertFailsWith<IndexOutOfBoundsException> { text[text.length] }
        assertFailsWith<IndexOutOfBoundsException> { text.subSequence(0, text.length + 1) }
    }

    @Test
    fun detachedBlocksKeepStructureAndTextWithRelativeOffsets() {
        val content = "intro\n\n# Title\n\n| a | b |\n|---|---|\n|  | 2 |\n||x|\n\n- one\n\n- two\n\n> quote `code`\n"
        val tree = MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable)
            .buildMarkdownTreeFromString(content as CharSequence)

        tree.children.forEach { original ->
            val (text, copy) = original.detachFrom(content)

            assertEquals(original.getTextInNode(content).toString(), text)
            assertEquals(0, copy.startOffset)
            assertEquals(text.length, copy.endOffset)
            assertSameShape(original, copy, content, text)
        }
    }

    @Test
    fun detachDoesNotOverflowOnDeepNesting() {
        var node: ASTNode = LeafASTNode(MarkdownTokenTypes.TEXT, 3, 4)
        repeat(100_000) { node = CompositeASTNode(MarkdownElementTypes.PARAGRAPH, listOf(node)) }

        val (text, copy) = node.detachFrom("abcd")

        assertEquals("d", text)
        assertEquals(0, copy.startOffset)
        assertEquals(1, copy.endOffset)
    }

    private fun assertSameShape(original: ASTNode, copy: ASTNode, content: String, text: String) {
        assertEquals(original.type, copy.type)
        assertTrue(original::class == copy::class, "${original::class} became ${copy::class}")
        assertEquals(original.getTextInNode(content).toString(), copy.getTextInNode(text).toString())
        assertEquals(original.children.size, copy.children.size)
        original.children.zip(copy.children).forEach { (originalChild, copyChild) ->
            assertSame(copy, copyChild.parent)
            assertSameShape(originalChild, copyChild, content, text)
        }
    }
}
