package com.mikepenz.markdown

import androidx.compose.runtime.getValue
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.mikepenz.aboutlibraries.ui.compose.produceLibraries
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.sample.App
import com.mikepenz.markdown.sample.desktop.resources.Res

/** Looked up by name, as only one of the modules is on the classpath, depending on the build. */
private val engines = mapOf(
    "commonmark" to "com.mikepenz.markdown.commonmark.CommonmarkMarkdownEngine",
    "commonmark-java" to "com.mikepenz.markdown.commonmarkjava.CommonmarkJavaMarkdownEngine",
).mapNotNull { (name, className) ->
    try {
        name to Class.forName(className).getDeclaredConstructor().newInstance() as MarkdownEngine
    } catch (_: ClassNotFoundException) {
        null
    }
}.toMap()

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "Markdown Sample") {
        val libraries by produceLibraries {
            Res.readBytes("files/aboutlibraries.json").decodeToString()
        }
        App(libraries, platformEngines = engines)
    }
}
