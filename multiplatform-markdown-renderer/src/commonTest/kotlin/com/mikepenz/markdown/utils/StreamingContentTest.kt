package com.mikepenz.markdown.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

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
}
