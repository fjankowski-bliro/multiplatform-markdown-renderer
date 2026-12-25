package com.mikepenz.markdown.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import com.mikepenz.markdown.parser.MarkdownEngine
import com.mikepenz.markdown.parser.MarkdownNode
import com.mikepenz.markdown.utils.lookupLinkDefinitions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
 */
@Composable
fun Flow<String>.collectAsStreamingMarkdownState(
    lookupLinks: Boolean = true,
    engine: MarkdownEngine = remember { JetBrainsMarkdownEngine() },
    referenceLinkHandler: ReferenceLinkHandler = remember { ReferenceLinkHandlerImpl() },
): StreamingMarkdownState {
    val markdownState = rememberStreamingMarkdownState(
        lookupLinks = lookupLinks,
        engine = engine,
        referenceLinkHandler = referenceLinkHandler,
    )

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
     * The accumulated markdown content.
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

    override val content: StringBuilder = StringBuilder()
    private val snapshotStateFlow: MutableStateFlow<StreamingMarkdownState.Snapshot> = MutableStateFlow(
        StreamingMarkdownState.Snapshot(emptyList(), emptyList()),
    )
    private val linkStateFlow: MutableStateFlow<Map<String, String?>> = MutableStateFlow(emptyMap())
    private val stableLinks = mutableMapOf<String, String?>()
    private var processedStableChildren = 0
    private val appendMutex = Mutex()
    private val stream = engine.openStream()

    // FIXME: use explicit backing fields with Kotlin 2.4
    override val snapshot: StateFlow<StreamingMarkdownState.Snapshot>
        get() = snapshotStateFlow.asStateFlow()
    // FIXME: use explicit backing fields with Kotlin 2.4
    override val links: StateFlow<Map<String, String?>>
        get() = linkStateFlow.asStateFlow()

    override suspend fun append(chunk: String): StreamingMarkdownState.Snapshot = appendMutex.withLock {
        content.append(chunk)
        val parsed = stream.append(chunk)

        if (lookupLinks) {
            val links = lookupLinks(parsed.stable, parsed.tail)
            links.forEach { (key, value) -> referenceLinkHandler.store(key, value) }
            linkStateFlow.value = links
        }
        val nextSnapshot = StreamingMarkdownState.Snapshot(
            stableAst = parsed.stable,
            unstableAstTail = parsed.tail,
        )
        snapshotStateFlow.value = nextSnapshot
        snapshotStateFlow.value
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
