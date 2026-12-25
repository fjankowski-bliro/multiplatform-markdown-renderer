package com.mikepenz.markdown.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class CodeBlockTest {

    private fun MarkdownNode.code(): String? = when (this) {
        is MarkdownNode.FencedCode -> code
        is MarkdownNode.IndentedCode -> code
        else -> children.firstNotNullOfOrNull { it.code() }
    }

    private fun assertCode(expected: String, markdown: String) =
        assertEquals(expected, JetBrainsMarkdownEngine().parse(markdown).code(), "code of $markdown")

    @Test
    fun unclosedFenceKeepsEveryLine() {
        assertCode("val a = 1\nval b = 2", "```kotlin\nval a = 1\nval b = 2")
        assertCode("a\nb\nc", "```\na\nb\nc")
        assertCode("a", "```\na\n")
    }

    @Test
    fun emptyFenceHasNoCode() {
        assertCode("", "```\n```")
        assertCode("", "```kotlin\n```")
        assertCode("", "```\n\n```")
        assertCode("", "> ```\n> ```")
    }

    @Test
    fun blankLinesInsideAFenceAreKept() {
        assertCode("\na\n\nb\n", "```\n\na\n\nb\n\n```")
    }

    @Test
    fun quotedFenceHasNoMarkers() {
        assertCode("a\nb", "> ```\n> a\n> b\n> ```")
        assertCode("a\nb", "> ```\n> a\n> b")
        assertCode("  a\n\nb", "> ```\n>   a\n> \n>b\n> ```")
        assertCode("  a\n\nb", "> > ```\n> >   a\n> >\n> > b\n> > ```")
    }

    @Test
    fun listNestedFenceKeepsItsOwnIndentation() {
        assertCode("    a\n\nb", "- ```\n      a\n\n  b\n  ```")
        assertCode("a\n  b", "1. x\n\n   ```\n   a\n     b\n   ```")
        assertCode("a\n    b", "> - ```\n>   a\n>       b\n>   ```")
        assertCode("a\n b", "- > ```\n  > a\n  >  b\n  > ```")
    }

    @Test
    fun indentedFenceStripsAtMostTheFenceIndentation() {
        assertCode("a\n  b\nc", "  ```\n  a\n    b\n c\n  ```")
        assertCode("    a", "```\n    a\n```")
        assertCode("a\n  b", "- x\n\n    ```\n    a\n      b\n    ```")
        assertCode("a\n b", ">   ```\n>   a\n>    b\n>   ```")
    }

    @Test
    fun windowsLineEndingsAreNormalised() {
        assertCode("a\nb", "    a\r\n    b")
        assertCode("a\nb", "```\r\na\r\nb")
    }

    @Test
    fun indentedCodeBlock() {
        assertCode("a\n\n  b", "    a\n\n      b\n")
        assertCode("    a", "        a")
        assertCode("a\nb", "\ta\n\tb")
        assertCode("a\nb", ">     a\n>     b\n")
        assertCode("a\n\nb\n\n  c", ">     a\n>\n>     b\n> \n>       c\n")
        assertCode("a\nb", "> >     a\n> >     b\n")
        assertCode("a\n  b\n\nc", "-     a\n        b\n\n      c")
    }
}
