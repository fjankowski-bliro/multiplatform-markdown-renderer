package com.mikepenz.markdown.model

import com.mikepenz.markdown.parser.JetBrainsMarkdownEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkerProcessorFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StreamingMarkdownThreadingTest {
    /** The parser asks for the factory on every parse, on the parsing thread. */
    private class ObservedFlavour(
        private val delegate: MarkdownFlavourDescriptor,
        private val onParse: () -> Unit,
    ) : MarkdownFlavourDescriptor by delegate {
        override val markerProcessorFactory: MarkerProcessorFactory
            get() {
                onParse()
                return delegate.markerProcessorFactory
            }
    }

    @Test
    fun appendParsesOffTheCallerThreadAndStoresLinksOnIt() {
        var parseThread: Thread? = null
        var storeThread: Thread? = null
        val handler = object : ReferenceLinkHandler {
            override fun store(label: String, destination: String?) {
                storeThread = Thread.currentThread()
            }

            override fun find(label: String): String = ""
        }
        val state = state(ObservedFlavour(GFMFlavourDescriptor()) { parseThread = Thread.currentThread() }, handler)

        runBlocking {
            val caller = Thread.currentThread()
            state.append("[a]: https://example.com\n")

            assertNotSame(caller, parseThread)
            assertSame(caller, storeThread)
        }
    }

    @Test
    fun startedAppendCompletesWhenTheCallerIsCancelled() = runBlocking {
        val parsing = CountDownLatch(1)
        val release = CountDownLatch(1)
        val state = state(
            ObservedFlavour(GFMFlavourDescriptor()) {
                parsing.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
        )

        val job = launch(Dispatchers.Default) { state.append("paragraph") }
        assertTrue(parsing.await(5, TimeUnit.SECONDS))
        job.cancel()
        release.countDown()
        job.join()

        assertEquals("paragraph", state.content.toString())
        assertEquals(1, state.snapshot.value.unstableAstTail.size)
    }

    @Test
    fun contentReadsStayConsistentWhileAppending() {
        val chunks = List(64) { "x".repeat(it * 8) + "\n\n" }
        val expected = chunks.joinToString("")
        val current = AtomicReference(state(GFMFlavourDescriptor()))
        val done = AtomicBoolean()
        var failure: Throwable? = null

        val reader = thread {
            try {
                while (!done.get()) {
                    val seen = current.get().content.toString()
                    check(expected.startsWith(seen)) { "not a prefix at length ${seen.length}" }
                }
            } catch (e: Throwable) {
                failure = e
            }
        }
        // many short-lived states: a torn read is most likely while the buffer still grows
        repeat(300) {
            current.set(state(GFMFlavourDescriptor()))
            runBlocking { chunks.forEach { chunk -> current.get().append(chunk) } }
            assertEquals(expected, current.get().content.toString())
        }
        done.set(true)
        reader.join()

        assertEquals(null, failure)
    }

    private fun state(
        flavour: MarkdownFlavourDescriptor,
        referenceLinkHandler: ReferenceLinkHandler = ReferenceLinkHandlerImpl(),
    ) = StreamingMarkdownStateImpl(lookupLinks = true, engine = JetBrainsMarkdownEngine(flavour), referenceLinkHandler = referenceLinkHandler)
}
