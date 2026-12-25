package com.mikepenz.markdown

import androidx.compose.runtime.getValue
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.mikepenz.aboutlibraries.ui.compose.produceLibraries
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.sample.App
import com.mikepenz.markdown.sample.desktop.resources.Res

/** Looked up by name, as its module is only on the classpath if the build includes it. */
private fun commonmarkEngine(): Map<String, MarkdownEngine> = try {
    val engine = Class.forName("com.mikepenz.markdown.commonmark.CommonmarkMarkdownEngine").getDeclaredConstructor().newInstance()
    mapOf("commonmark" to engine as MarkdownEngine)
} catch (_: ClassNotFoundException) {
    emptyMap()
}

private val engines = commonmarkEngine()

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "Markdown Sample") {
        val libraries by produceLibraries {
            Res.readBytes("files/aboutlibraries.json").decodeToString()
        }
        App(libraries, platformEngines = engines)
    }
}
