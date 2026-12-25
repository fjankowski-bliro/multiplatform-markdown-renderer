package com.mikepenz.markdown.compose.elements

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.colors
import com.mikepenz.markdown.compose.Markdown
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.typography
import kotlin.test.Test

/** A table's width is columns * cell width, which must never exceed what Compose `Constraints` can hold. */
@OptIn(ExperimentalTestApi::class)
class WideTableTest {
    private fun table(columns: Int, rows: Int) =
        "|a".repeat(columns) + "|\n" + "|-".repeat(columns) + "|\n" + ("|b".repeat(columns) + "|\n").repeat(rows)

    private fun assertRenders(
        columns: Int,
        rows: Int,
        cellWidth: Dp = 160.dp,
        container: @Composable (@Composable () -> Unit) -> Unit = { it() },
    ) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f)) {
                container {
                    Markdown(table(columns, rows), colors, typography, dimens = markdownDimens(tableCellWidth = cellWidth), immediate = true)
                }
            }
        }
        onNode(SemanticsMatcher("table with $columns columns") {
            it.config.getOrNull(SemanticsProperties.CollectionInfo)?.columnCount == columns
        }).assertExists()
    }

    @Test
    fun thousandColumnsRender() = assertRenders(columns = 1000, rows = 1)

    @Test
    fun tallAndWideTableRendersInAScrollingParent() = assertRenders(columns = 2, rows = 300, cellWidth = 100_000.dp) { content ->
        Box(Modifier.verticalScroll(rememberScrollState())) { content() }
    }

    @Test
    fun wideTableRendersInAVeryTallParent() = assertRenders(columns = 1000, rows = 1) { content ->
        Box(Modifier.requiredHeight(11_000.dp)) { content() }
    }

    // 31998px, just below the height from which the narrower limit applies
    @Test
    fun wideTableRendersInAParentJustBelowTheHeightThreshold() = assertRenders(columns = 1000, rows = 1) { content ->
        Box(Modifier.requiredHeight(10_666.dp)) { content() }
    }
}
