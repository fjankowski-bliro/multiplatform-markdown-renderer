package com.mikepenz.markdown.utils

import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.ASTNodeBuilder
import org.intellij.markdown.ast.CompositeASTNode
import org.intellij.markdown.ast.LeafASTNode
import org.intellij.markdown.parser.CancellationToken
import kotlin.concurrent.Volatile

/**
 * Append-only text with a single writer and any number of concurrent readers.
 * Published characters never change, so a reader only has to read [length] before the array.
 */
internal class AppendOnlyText : CharSequence {
    @Volatile
    private var chars = CharArray(16)

    @Volatile
    private var size = 0

    override val length: Int get() = size

    fun append(text: String) {
        val newSize = size + text.length
        var target = chars
        if (newSize > target.size) target = target.copyOf(maxOf(newSize, target.size * 2))
        for (i in text.indices) target[size + i] = text[i]
        chars = target
        size = newSize
    }

    override fun get(index: Int): Char {
        if (index < 0 || index >= length) throw IndexOutOfBoundsException("index $index, length $length")
        return chars[index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
        if (endIndex > length) throw IndexOutOfBoundsException("end $endIndex, length $length")
        return chars.concatToString(startIndex, endIndex)
    }

    override fun toString(): String {
        val end = length // before `chars`: an older array may be shorter than a newer length
        return chars.concatToString(0, end)
    }
}

/**
 * Returns the text of this block alone, and a copy of this node whose offsets point into that text.
 */
internal fun ASTNode.detachFrom(content: CharSequence): Pair<String, ASTNode> {
    // breadth first instead of recursion: input may nest arbitrarily deep
    val nodes = arrayListOf(this)
    var index = 0
    while (index < nodes.size) nodes.addAll(nodes[index++].children)

    // empty composites (e.g. empty table cells) report 0..0, so only leaves tell where the block really is
    val leaves = nodes.filter { it !is CompositeASTNode }
    val start = leaves.minOfOrNull { it.startOffset } ?: 0
    val end = leaves.maxOfOrNull { it.endOffset } ?: 0

    // the parser's own factory keeps the node subclasses of lists, and sets `parent`
    val builder = ASTNodeBuilder("", CancellationToken.NonCancellable)
    val copies = arrayOfNulls<ASTNode>(nodes.size)
    var firstChild = nodes.size
    for (i in nodes.indices.reversed()) {
        val node = nodes[i]
        copies[i] = if (node is CompositeASTNode) {
            firstChild -= node.children.size
            builder.createCompositeNode(node.type, List(node.children.size) { copies[firstChild + it]!! })
        } else {
            LeafASTNode(node.type, node.startOffset - start, node.endOffset - start)
        }
    }
    return content.substring(start, end) to copies[0]!!
}
