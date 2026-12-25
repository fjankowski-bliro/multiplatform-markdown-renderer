package com.mikepenz.markdown

import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.mikepenz.aboutlibraries.ui.compose.produceLibraries
import com.mikepenz.markdown.micromark.MicromarkMarkdownEngine
import com.mikepenz.markdown.sample.App
import com.mikepenz.markdown.sample.web.resources.Res

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val engines = mapOf("micromark" to MicromarkMarkdownEngine())
    ComposeViewport {
        val libraries by produceLibraries {
            Res.readBytes("files/aboutlibraries.json").decodeToString()
        }
        App(libraries, platformEngines = engines)
    }
}
