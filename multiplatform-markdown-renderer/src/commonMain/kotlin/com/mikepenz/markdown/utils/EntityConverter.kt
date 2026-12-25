package com.mikepenz.markdown.utils

import org.intellij.markdown.html.entities.Entities

/**
 * Based on: https://github.com/JetBrains/markdown/blob/master/src/commonMain/kotlin/org/intellij/markdown/html/entities/EntityConverter.kt
 * Removed HTML focused escaping by https://github.com/mikepenz/multiplatform-markdown-renderer/pull/222
 */
object EntityConverter {
    private const val ESCAPE_ALLOWED_STRING = """!"#\$%&'\(\)\*\+,\-.\/:;<=>\?@\[\\\]\^_`{\|}~"""
    private val REGEX = Regex("""&(?:([a-zA-Z0-9]+)|#([0-9]{1,8})|#[xX]([a-fA-F0-9]{1,8}));|(["&<>])""")
    private val REGEX_ESCAPES = Regex("${REGEX.pattern}|\\\\([$ESCAPE_ALLOWED_STRING])")

    fun replaceEntities(
        text: CharSequence,
        processEntities: Boolean,
        processEscapes: Boolean,
    ): String {
        val regex = if (processEscapes) REGEX_ESCAPES else REGEX
        return regex.replace(text) { match ->
            val g = match.groups
            when {
                g.size > 5 && g[5] != null -> g[5]!!.value[0].toString()
                g[4] != null -> match.value
                else -> {
                    val code = when {
                        !processEntities -> null
                        g[1] != null -> Entities.map[match.value]
                        g[2] != null -> g[2]!!.value.toInt()
                        g[3] != null -> g[3]!!.value.toIntOrNull(16) ?: 0
                        else -> null
                    }
                    code?.let(::codePointToString) ?: "&${match.value.substring(1)}"
                }
            }
        }
    }

    /** Characters above U+FFFF consist of two [Char]s, and invalid ones are replaced as CommonMark requires. */
    private fun codePointToString(code: Int): String = when {
        code <= 0 || code in 0xD800..0xDFFF || code > 0x10FFFF -> "\uFFFD"
        code <= 0xFFFF -> code.toChar().toString()
        else -> {
            val offset = code - 0x10000
            charArrayOf((0xD800 + (offset shr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
        }
    }
}
