package com.mikepenz.markdown.utils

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
