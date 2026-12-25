package com.mikepenz.markdown.compose

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownText
import com.mikepenz.markdown.compose.elements.testColors
import com.mikepenz.markdown.compose.elements.testTypography
import com.mikepenz.markdown.model.BulletHandler
import com.mikepenz.markdown.model.StreamingMarkdownStateImpl
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.markdownPadding
import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.parser.MarkdownStream
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MarkdownElementTest {

    private fun render(
        markdown: String,
        components: MarkdownComponents = markdownComponents(),
        engine: MarkdownEngine = JetBrainsMarkdownEngine(),
        check: ComposeUiTest.() -> Unit = {},
    ) = runComposeUiTest {
        setContent {
            val handler = BulletHandler { ordered, bullet, index, number, _ -> "$ordered $bullet ${number + index}" }
            CompositionLocalProvider(LocalBulletListHandler provides handler, LocalOrderedListHandler provides handler) {
                Markdown(
                    markdown, testColors, testTypography, immediate = true, components = components, engine = engine,
                    padding = markdownPadding(block = 10.dp),
                )
            }
        }
        check()
    }

    /** The space between the paragraphs `a` and `b`. */
    private fun gap(markdown: String): Dp {
        var gap = 0.dp
        render(markdown) { gap = onNodeWithText("b").getBoundsInRoot().top - onNodeWithText("a").getBoundsInRoot().bottom }
        return gap
    }

    @Test
    fun blocksAreSpacedByTheirLineBreaks() {
        assertEquals(30.dp, gap("a\n\nb"))
        assertEquals(40.dp, gap("a\n\n\nb"))
        // The definition isn't shown, but has the spacing of a block
        assertEquals(60.dp, gap("a\n\n[c]: d\n\nb"))
    }

    @Test
    fun customRendersBlocksWithoutAComponent() {
        val rendered = linkedSetOf<String>()
        render("a\n\n<div>\nb\n</div>\n\n[c]: d", markdownComponents(custom = { rendered += it.node::class.simpleName!! }))
        assertEquals(listOf("HtmlBlock", "LinkDefinition"), rendered.toList())
    }

    @Test
    fun componentsCanBeShared() {
        val rendered = linkedSetOf<String>()
        val shared: MarkdownComponent<MarkdownNode> = { rendered += it.content.substring(it.node.start, it.node.end) }
        render("# a\n\nb\n===\n\n> c\n\n- d", markdownComponents(heading1 = shared, setextHeading1 = shared, blockQuote = shared, unorderedList = shared))
        assertEquals(listOf("# a", "b\n===", "> c", "- d"), rendered.toList())
    }

    @Test
    fun bulletHandlersReceiveTheMarker() {
        render("3) a\n9) b\n\n* c") {
            onNodeWithText("true 3) 3").assertExists()
            onNodeWithText("true 9) 4").assertExists()
            onNodeWithText("false * 1").assertExists()
        }
    }

    @Test
    fun cellsOfShortTableRowsAreAligned() {
        render("| a | b | c |\n|---|---|---|\n| d | e |") {
            assertEquals(onNodeWithText("b").getBoundsInRoot().left, onNodeWithText("e").getBoundsInRoot().left)
        }
    }

    @Test
    fun textOfANode() {
        render("**a** b", markdownComponents(paragraph = { MarkdownText(it.content, it.node, it.typography.text) })) {
            onNodeWithText("a b").assertExists()
        }
    }

    /** Blocks an engine adds are rendered through their children. */
    @Test
    fun customBlocks() {
        class Panel(override val children: List<MarkdownNode>) : MarkdownNode.CustomBlock {
            override val start = 0
            override val end = 1
        }

        val text = MarkdownNode.Text(0, 1, "text")
        val engine = object : MarkdownEngine {
            override fun parse(content: String) =
                MarkdownNode.Document(0, 1, listOf(Panel(listOf(Panel(listOf(text)), MarkdownNode.Heading(0, 1, 1, listOf(text.copy(text = "title")))))))

            override fun openStream(): MarkdownStream = error("not used")
        }
        render("-", engine = engine) {
            onNodeWithText("text").assertExists()
            onNodeWithText("title").assertExists()
        }
    }

    @Test
    fun streamedReferencesBecomeLinksOnceDefined() = runComposeUiTest {
        val state = StreamingMarkdownStateImpl(true, JetBrainsMarkdownEngine(), ReferenceLinkHandlerImpl())
        setContent { Markdown(state, testColors, testTypography) }
        runBlocking { state.append("# a [b]\n") }
        onNodeWithText("a [b]").assertExists()
        runBlocking { state.append("[b]: /u\n\n") }
        onNodeWithText("a b").assertExists()
    }
}
