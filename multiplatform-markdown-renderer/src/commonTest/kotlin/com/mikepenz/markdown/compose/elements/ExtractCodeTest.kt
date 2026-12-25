package com.mikepenz.markdown.compose.elements

import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.test.assertEquals

class ExtractCodeTest {

    private fun ASTNode.find(vararg types: IElementType): ASTNode? =
        if (type in types) this else children.firstNotNullOfOrNull { it.find(*types) }

    private fun assertCode(
        expected: String,
        markdown: String,
        vararg types: IElementType = arrayOf(MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK),
    ) {
        val tree = MarkdownParser(
            flavour = GFMFlavourDescriptor(),
            cancellationToken = CancellationToken.NonCancellable,
        ).buildMarkdownTreeFromString(markdown as CharSequence)
        assertEquals(expected, extractCode(markdown, tree.find(*types)!!), "code of $markdown")
    }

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
    fun otherNodesKeepTheirSource() {
        assertCode("<div>\n  <b>hi</b>\n</div>", "text\n\n<div>\n  <b>hi</b>\n</div>\n", MarkdownElementTypes.HTML_BLOCK)
        assertCode("some *text*", "some *text*", MarkdownElementTypes.PARAGRAPH)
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
