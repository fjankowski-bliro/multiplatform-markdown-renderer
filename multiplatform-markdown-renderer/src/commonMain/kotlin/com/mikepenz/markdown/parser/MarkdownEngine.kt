package com.mikepenz.markdown.parser

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable

/**
 * Turns markdown text into [MarkdownNode]s, and thereby hides the actual parser library from the renderer.
 *
 * Engines are used as `remember` keys, so create one and reuse it.
 *
 * The text is untrusted and rendering is recursive, so show inline elements nested deeper than about 50 levels as their source.
 * Blocks are limited by the renderer.
 */
@Stable
interface MarkdownEngine {
    /**
     * Parses a complete document.
     *
     * Runs on a background thread by default, and may be called from several threads at once.
     * Anything thrown is reported to the UI as an error state.
     */
    fun parse(content: String): MarkdownNode.Document

    /**
     * Starts a new, empty document that grows through [MarkdownStream.append].
     *
     * By default, every chunk parses the whole text again. Override this if the parser can continue where it stopped.
     */
    fun openStream(): MarkdownStream = object : MarkdownStream {
        private val content = StringBuilder()

        override fun append(chunk: String) =
            MarkdownStream.Snapshot(stable = emptyList(), tail = parse(content.append(chunk).toString()).children)
    }
}

/**
 * An append-only document, e.g. for text that is still being generated.
 *
 * Calls to [append] never overlap, implementations don't need to synchronize.
 */
interface MarkdownStream {
    /** Adds [chunk] to the end of the document. A chunk may end anywhere, even in the middle of a word, marker or emoji. */
    fun append(chunk: String): Snapshot

    /**
     * The whole document so far: [stable] followed by [tail]. Offsets are relative to the start of the document.
     *
     * @param stable Blocks that no later chunk can change. Later snapshots start with the same instances.
     * @param tail Blocks that may still change. An engine without incremental parsing can return everything here.
     */
    @Immutable
    data class Snapshot(
        val stable: List<MarkdownNode.Block>,
        val tail: List<MarkdownNode.Block>,
    )
}
