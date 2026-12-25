package com.mikepenz.markdown.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.parser.MarkdownEngine

internal data class MarkdownSample(
    val title: String,
    val content: @Composable (Modifier, MarkdownEngine) -> Unit,
)

private val SAMPLES = listOf(
    MarkdownSample("Playground") { modifier, engine -> MarkDownPage(modifier, "files/sample.md", engine) },
    MarkdownSample("Streaming") { modifier, engine -> StreamingMarkDownPage(modifier, "files/sample.md", engine) },
    MarkdownSample("Tables") { modifier, engine -> MarkDownPage(modifier, "files/sample-tables.md", engine) },
    MarkdownSample("Images") { modifier, engine -> MarkDownPage(modifier, "files/sample-images.md", engine) },
    MarkdownSample("Flow") { modifier, engine -> FlowMarkdownPage(modifier, engine) },
    MarkdownSample("Recompositions") { modifier, engine -> RecompositionPage(modifier, engine) },
)

@Composable
internal fun SamplesPage(engine: MarkdownEngine, modifier: Modifier = Modifier) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val samples = remember { SAMPLES }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp) {
            samples.forEachIndexed { index, sample ->
                Tab(
                    selected = index == selected,
                    onClick = { selected = index },
                    text = { Text(sample.title) },
                )
            }
        }
        // Starts over with the new engine, so that nothing is left from the previous one
        key(engine) {
            samples[selected].content(Modifier.fillMaxSize(), engine)
        }
    }
}
