package com.mikepenz.markdown.compose.elements

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.parser.MarkdownNode

@Composable
fun MarkdownCheckBox(
    content: String,
    node: MarkdownNode.ListItem,
    style: TextStyle,
    checkedIndicator: @Composable (Boolean, Modifier) -> Unit = { checked, modifier ->
        MarkdownText(
            content = "[${if (checked) "x" else " "}] ",
            node = node,
            modifier = modifier,
            style = style.copy(fontFamily = FontFamily.Monospace)
        )
    },
) {
    Row {
        checkedIndicator(node.checked == true, Modifier.padding(end = 4.dp))
    }
}
