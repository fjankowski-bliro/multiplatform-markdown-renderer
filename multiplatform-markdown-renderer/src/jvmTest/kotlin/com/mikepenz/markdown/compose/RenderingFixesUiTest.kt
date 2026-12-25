package com.mikepenz.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.colors
import com.mikepenz.markdown.compose.components.CurrentComponentsBridge
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.extendedspans.ExtendedSpanPainter
import com.mikepenz.markdown.compose.extendedspans.ExtendedSpans
import com.mikepenz.markdown.compose.extendedspans.SpanDrawInstructions
import com.mikepenz.markdown.model.ImageData
import com.mikepenz.markdown.model.ImageTransformer
import com.mikepenz.markdown.model.StreamingMarkdownState
import com.mikepenz.markdown.model.collectAsStreamingMarkdownState
import com.mikepenz.markdown.model.markdownAlertColors
import com.mikepenz.markdown.model.markdownExtendedSpans
import com.mikepenz.markdown.texts
import com.mikepenz.markdown.typography
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every image loads as a large one, which is shown as a block of its own. */
private object LargeImageTransformer : ImageTransformer {
    private val painter = object : Painter() {
        override val intrinsicSize = Size(300f, 300f)
        override fun DrawScope.onDraw() = Unit
    }

    @Composable
    override fun transform(link: String) = ImageData(painter)
}

@OptIn(ExperimentalTestApi::class)
class RenderingFixesUiTest {

    // an image is only promoted to a block if the line height is known
    private val sized = typography.copy(paragraph = TextStyle(fontSize = 14.sp))

    private fun renderedTexts(markdown: String): List<String> {
        var texts = emptyList<String>()
        runComposeUiTest {
            setContent { Markdown(markdown, colors, typography, immediate = true) }
            waitForIdle()
            texts = onRoot(useUnmergedTree = true).fetchSemanticsNode().texts()
        }
        return texts
    }

    @Test
    fun indentedOrderedListKeepsItsStartNumber() {
        assertEquals(listOf("3. ", "a", "4. ", "b"), renderedTexts(" 3. a\n 4. b"))
    }

    @Test
    fun upperCaseTaskIsChecked() {
        assertTrue("[x] " in renderedTexts("- [X] done"))
    }

    @Test
    fun shortTableRowHasACellPerColumn() = runComposeUiTest {
        setContent { Markdown("| a | b | c |\n|-|-|-|\n| 1 | 2 |", colors, typography, immediate = true) }
        onAllNodes(SemanticsMatcher("body cell") {
            it.config.getOrNull(SemanticsProperties.CollectionItemInfo)?.rowIndex == 1
        }, useUnmergedTree = true).assertCountEquals(3)
    }

    @Test
    fun listItemsUseTheListStyle() = runComposeUiTest {
        val sizes = mutableMapOf<Boolean, Float>()
        val components = markdownComponents(
            paragraph = { model ->
                sizes[model.node.parent?.type?.name == "LIST_ITEM"] = model.typography.paragraph.fontSize.value
                CurrentComponentsBridge.paragraph(model)
            },
        )
        val styles = typography.copy(paragraph = TextStyle(fontSize = 20.sp), list = TextStyle(fontSize = 10.sp))
        setContent { Markdown("text\n\n- item", colors, styles, components = components, immediate = true) }
        waitForIdle()
        assertEquals(mapOf(false to 20f, true to 10f), sizes)
    }

    @Test
    fun brokenImageDoesNotShiftLaterBlockImages() = runComposeUiTest {
        val content = "![x][missing] ![y](http://y.png)"
        val rendered = mutableSetOf<String>()
        val components = markdownComponents(
            image = { rendered += it.content.substring(it.node.startOffset, it.node.endOffset) },
        )
        setContent {
            Markdown(content, colors, sized, imageTransformer = LargeImageTransformer, components = components, immediate = true)
        }
        waitUntil(timeoutMillis = 5_000) { rendered.isNotEmpty() }
        assertEquals(setOf("![y](http://y.png)"), rendered)
    }

    @Test
    fun linkedBlockImageOpensItsLink() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                Markdown("[![shot](big.png)](https://e.com)", colors, sized, imageTransformer = LargeImageTransformer, immediate = true)
            }
        }
        waitForIdle()
        onNodeWithContentDescription("shot").performClick()
        assertEquals(listOf("https://e.com"), opened)
    }

    @Test
    fun splitParagraphDrawsTheDecorationsOfEachPart() = runComposeUiTest {
        val drawn = mutableSetOf<String>()
        val painter = object : ExtendedSpanPainter() {
            override fun decorate(span: SpanStyle, start: Int, end: Int, text: AnnotatedString, builder: AnnotatedString.Builder) = span

            override fun decorate(
                linkAnnotation: LinkAnnotation,
                start: Int,
                end: Int,
                text: AnnotatedString,
                builder: AnnotatedString.Builder,
            ) = linkAnnotation

            override fun drawInstructionsFor(layoutResult: TextLayoutResult, color: Color?) =
                SpanDrawInstructions { drawn += layoutResult.layoutInput.text.text.trim() }
        }
        val spans = ExtendedSpans(painter)
        setContent {
            Markdown(
                "before ![big](u.png) after",
                colors,
                sized,
                imageTransformer = LargeImageTransformer,
                extendedSpans = markdownExtendedSpans { spans },
                immediate = true,
            )
        }
        waitForIdle()
        onRoot().captureToImage()
        assertEquals(setOf("before", "after"), drawn)
    }

    @Test
    fun quoteBarIsOnTheStartSideInRightToLeft() = assertBarOnTheRight("> quote")

    @Test
    fun alertBarIsOnTheStartSideInRightToLeft() = assertBarOnTheRight("> [!NOTE]\n> note")

    private fun assertBarOnTheRight(markdown: String) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Markdown(
                    markdown,
                    colors.copy(alert = markdownAlertColors(note = Color.Red)),
                    typography.copy(quote = TextStyle(color = Color.Red)),
                    Modifier.testTag("md"),
                    immediate = true,
                )
            }
        }
        val pixels = onNodeWithTag("md").captureToImage().toPixelMap()
        // the bar is the tallest thing in that color
        val bar = (0 until pixels.width).maxBy { x -> (0 until pixels.height).count { pixels[x, it] == Color.Red } }
        assertTrue(bar > pixels.width / 2, "bar at column $bar of ${pixels.width}")
    }

    @Test
    fun aNewFlowStartsANewAnswer() = runComposeUiTest {
        var flow: Flow<String> by mutableStateOf(flowOf("old"))
        lateinit var state: StreamingMarkdownState
        setContent {
            state = flow.collectAsStreamingMarkdownState()
            // rendered: the old answer's snapshot must not be drawn from the new, still empty content
            Markdown(streamingMarkdownState = state, colors = colors, typography = typography)
        }
        waitUntil(timeoutMillis = 5_000) { state.content.toString() == "old" }

        flow = flowOf("new")
        waitUntil(timeoutMillis = 5_000) { "new" in state.content }
        assertEquals("new", state.content.toString())
    }
}
