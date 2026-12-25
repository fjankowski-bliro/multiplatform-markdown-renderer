package com.mikepenz.markdown.m3.elements

import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role.Companion.Checkbox
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.compose.elements.MarkdownCheckBox
import com.mikepenz.markdown.parser.MarkdownNode

@Composable
fun MarkdownCheckBox(
    content: String,
    node: MarkdownNode.ListItem,
    style: TextStyle,
) = MarkdownCheckBox(
    content = content,
    node = node,
    style = style,
    checkedIndicator = { checked, modifier ->
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            modifier = modifier.semantics {
                role = Checkbox
                toggleableState = ToggleableState(checked)
            },
        )
    },
)