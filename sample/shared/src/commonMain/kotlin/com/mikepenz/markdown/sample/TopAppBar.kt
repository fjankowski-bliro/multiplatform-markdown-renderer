package com.mikepenz.markdown.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.sample.icon.Github
import com.mikepenz.markdown.sample.icon.OpenSourceInitiative

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TopAppBar(
    isDarkMode: Boolean,
    onThemeToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    engineNames: Collection<String>,
    selectedEngine: String,
    onEngineSelected: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    TopAppBar(
        title = { Text("Markdown", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            Box {
                var expanded by remember { mutableStateOf(false) }
                TextButton(onClick = { expanded = true }) { Text("Parser: $selectedEngine") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    engineNames.forEach { name ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = {
                                expanded = false
                                onEngineSelected(name)
                            },
                        )
                    }
                }
            }
            IconButton(onClick = onClick) {
                Icon(
                    imageVector = OpenSourceInitiative,
                    contentDescription = "Open Source"
                )
            }
            IconButton(onClick = {
                uriHandler.openUri("https://github.com/mikepenz/multiplatform-markdown-renderer")
            }) {
                Icon(
                    imageVector = Github,
                    contentDescription = "GitHub"
                )
            }
            Switch(
                checked = isDarkMode,
                onCheckedChange = onThemeToggle,
                modifier = Modifier.padding(end = 16.dp)
            )
        }
    )
}
