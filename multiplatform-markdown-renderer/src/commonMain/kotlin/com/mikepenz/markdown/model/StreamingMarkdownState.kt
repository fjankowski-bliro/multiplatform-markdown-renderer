package com.mikepenz.markdown.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.utils.AppendOnlyText
import com.mikepenz.markdown.utils.lookupLinkDefinitions
import com.mikepenz.markdown.utils.plainSource
import com.mikepenz.markdown.utils.scanContainerPrefix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
fun rememberStreamingMarkdownState(
    lookupLinks: Boolean = true,
    engine: MarkdownEngine = remember { JetBrainsMarkdownEngine() },
    referenceLinkHandler: ReferenceLinkHandler = remember { ReferenceLinkHandlerImpl() },
): StreamingMarkdownState = remember(lookupLinks, engine, referenceLinkHandler) {
    StreamingMarkdownStateImpl(
        lookupLinks = lookupLinks,
        engine = engine,
        referenceLinkHandler = referenceLinkHandler,
    )
}

/**
 * Collects append-only markdown chunks from this [Flow] into a remembered [StreamingMarkdownState].
 *
 * A new [Flow] instance starts a new, empty state. The instance must therefore stay the same across recompositions:
 * `remember` it, or keep it in a view model, rather than creating or transforming it in the composable.
 */
@Composable
fun Flow<String>.collectAsStreamingMarkdownState(
    lookupLinks: Boolean = true,
    engine: MarkdownEngine = remember { JetBrainsMarkdownEngine() },
    referenceLinkHandler: ReferenceLinkHandler = remember(this) { ReferenceLinkHandlerImpl() },
): StreamingMarkdownState {
    val markdownState = remember(this, lookupLinks, engine, referenceLinkHandler) {
        StreamingMarkdownStateImpl(
            lookupLinks = lookupLinks,
            engine = engine,
            referenceLinkHandler = referenceLinkHandler,
        )
    }

    LaunchedEffect(this, markdownState) {
        collect { chunk ->
            markdownState.append(chunk)
        }
    }

    return markdownState
}

@Stable
interface StreamingMarkdownState {
    /**
     * The accumulated markdown content. Safe to read from any thread while [append] runs.
     */
    val content: CharSequence

    /** The current state of the markdown parsing */
    val snapshot: StateFlow<Snapshot>

    /** The links found in the markdown content */
    val links: StateFlow<Map<String, String?>>

    /** The [ReferenceLinkHandler] to store links in. */
    val referenceLinkHandler: ReferenceLinkHandler

    /**
     * The only way to update this [StreamingMarkdownState].
     *
     * This method is append-only. Callers should append chunks in source order.
     * Parsing runs on [Dispatchers.Default]. An append which has started also completes if the caller is cancelled.
     * If a line starts with too many container markers to be parsed, or the parser fails, this and all later snapshots
     * hold the whole [content] as one plain text paragraph.
     */
    suspend fun append(chunk: String): Snapshot

    /**
     * The blocks of the whole document.
     *
     * @param stableAst Blocks that no later chunk can change.
     * @param unstableAstTail The blocks after them, which may still change.
     */
    @Immutable
    data class Snapshot(
        val stableAst: List<MarkdownNode.Block>,
        val unstableAstTail: List<MarkdownNode.Block>,
    )
}

@Stable
internal class StreamingMarkdownStateImpl(
    private val lookupLinks: Boolean,
    engine: MarkdownEngine,
    override val referenceLinkHandler: ReferenceLinkHandler,
) : StreamingMarkdownState {
    internal constructor(input: Input) : this(
        lookupLinks = input.lookupLinks,
        engine = input.engine,
        referenceLinkHandler = input.referenceLinkHandler,
    )

    override val content: AppendOnlyText = AppendOnlyText()
    private val snapshotStateFlow: MutableStateFlow<StreamingMarkdownState.Snapshot> = MutableStateFlow(
        StreamingMarkdownState.Snapshot(emptyList(), emptyList()),
    )
    private val linkStateFlow: MutableStateFlow<Map<String, String?>> = MutableStateFlow(emptyMap())
    private val stableLinks = mutableMapOf<String, String?>()
    private var processedStableChildren = 0
    private var endsWithCr = false
    private var containerPrefix: Int? = 0
    private var parserFailed = false
    private val appendMutex = Mutex()
    private val stream = engine.openStream()

    // FIXME: use explicit backing fields with Kotlin 2.4
    override val snapshot: StateFlow<StreamingMarkdownState.Snapshot>
        get() = snapshotStateFlow.asStateFlow()
    // FIXME: use explicit backing fields with Kotlin 2.4
    override val links: StateFlow<Map<String, String?>>
        get() = linkStateFlow.asStateFlow()

    override suspend fun append(chunk: String): StreamingMarkdownState.Snapshot = appendMutex.withLock {
        // cancelled half way, the content and parser would be ahead of the published snapshot
        withContext(NonCancellable) {
            val (nextSnapshot, links) = withContext(Dispatchers.Default) { parse(chunk) }
            // published on the caller's context: a ReferenceLinkHandler need not be thread-safe
            if (links != null) {
                links.forEach { (key, value) -> referenceLinkHandler.store(key, value) }
                linkStateFlow.value = links
            }
            snapshotStateFlow.value = nextSnapshot
            snapshotStateFlow.value
        }
    }

    private fun parse(chunk: String): Pair<StreamingMarkdownState.Snapshot, Map<String, String?>?> {
        // a CR already ended its line, so the LF completing a CRLF pair split across chunks is dropped
        val text = (if (endsWithCr) chunk.removePrefix("\n") else chunk).replace("\r\n", "\n").replace('\r', '\n')
        if (chunk.isNotEmpty()) endsWithCr = chunk.endsWith('\r')
        content.append(text)
        containerPrefix = containerPrefix?.let { scanContainerPrefix(text, it) }
        // the parser keeps the text it failed on, so it is not fed again
        val parsed = if (parserFailed || containerPrefix == null) null else runCatching { stream.append(text) }.getOrNull()
        if (parsed == null) {
            parserFailed = true
            return StreamingMarkdownState.Snapshot(emptyList(), listOf(plainSource(content.toString()))) to null
        }

        val links = if (lookupLinks) lookupLinks(parsed.stable, parsed.tail) else null
        return StreamingMarkdownState.Snapshot(stableAst = parsed.stable, unstableAstTail = parsed.tail) to links
    }

    private fun lookupLinks(
        stableChildren: List<MarkdownNode.Block>,
        unstableTail: List<MarkdownNode.Block>,
    ): Map<String, String?> {
        while (processedStableChildren < stableChildren.size) {
            lookupLinkDefinitions(stableLinks, stableChildren[processedStableChildren], content)
            processedStableChildren += 1
        }
        return stableLinks.toMutableMap().also { links ->
            unstableTail.forEach { node ->
                lookupLinkDefinitions(links, node, content)
            }
        }
    }
}
