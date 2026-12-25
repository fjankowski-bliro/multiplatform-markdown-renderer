package com.mikepenz.markdown.compose.elements

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.parser.MarkdownNode

@Composable
fun MarkdownHeader(
    content: String,
    node: MarkdownNode.Heading,
    style: TextStyle,
) = MarkdownText(
    modifier = Modifier.semantics {
        heading()
    },
    content = content,
    node = node,
    style = style,
    annotatorSettings = annotatorSettings(),
)
