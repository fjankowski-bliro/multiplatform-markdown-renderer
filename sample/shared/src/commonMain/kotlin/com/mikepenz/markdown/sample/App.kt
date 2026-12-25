package com.mikepenz.markdown.sample

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.markdown.huarangmeng.HuarangmengMarkdownEngine
import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.sample.theme.SampleTheme

/** @param platformEngines Engines by name that are not available on all platforms. */
@Composable
fun App(
    libraries: Libs?,
    modifier: Modifier = Modifier,
    platformEngines: Map<String, MarkdownEngine> = emptyMap(),
) {
    val engines = remember(platformEngines) {
        mapOf("JetBrains" to JetBrainsMarkdownEngine(), "huarangmeng" to HuarangmengMarkdownEngine()) + platformEngines
    }
    var engineName by remember { mutableStateOf(engines.keys.first()) }
    val isSystemInDarkMode = isSystemInDarkTheme()
    var darkMode by remember { mutableStateOf(isSystemInDarkMode) }
    var showLicenses by remember { mutableStateOf(false) }
    SampleTheme(darkMode) {
        Scaffold(
            topBar = {
                TopAppBar(
                    isDarkMode = darkMode,
                    onThemeToggle = { darkMode = !darkMode },
                    onClick = { showLicenses = !showLicenses },
                    engineNames = engines.keys,
                    selectedEngine = engineName,
                    onEngineSelected = { engineName = it },
                )
            },
            modifier = modifier
        ) { contentPadding ->
            if (showLicenses) {
                LicensesPage(libraries = libraries, contentPadding = contentPadding)
            } else {
                SamplesPage(engine = engines.getValue(engineName), modifier = Modifier.padding(contentPadding))
            }
        }
    }
}
