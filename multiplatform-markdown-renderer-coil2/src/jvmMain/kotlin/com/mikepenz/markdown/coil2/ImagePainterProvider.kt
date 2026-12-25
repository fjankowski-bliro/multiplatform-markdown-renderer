package com.mikepenz.markdown.coil2

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Image
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private const val CONNECT_TIMEOUT_MS = 5_000
private const val READ_TIMEOUT_MS = 10_000
private const val MAX_DOWNLOAD_MILLIS = 30_000L
private const val MAX_DOWNLOAD_BYTES = 10 * 1024 * 1024
private const val MAX_IMAGE_PIXELS = 32L * 1024 * 1024
private const val MAX_CACHE_BYTES = 64L * 1024 * 1024
private const val MAX_CACHE_ENTRIES = 64

@Composable
internal actual fun imagePainter(url: String): Painter? {
    return fetchImage(url)?.let { BitmapPainter(it) }
}


@Composable
internal actual fun painterIntrinsicSize(painter: Painter): Size {
    return painter.intrinsicSize
}

@Composable
fun fetchImage(url: String): ImageBitmap? {
    var image by remember(url) { mutableStateOf(cached(url)) }
    LaunchedEffect(url) {
        image = loadPicture(url)
    }
    return image
}

// Least recently used first, guarded by itself.
private val cache = LinkedHashMap<String, ImageBitmap>(16, 0.75f, true)

private fun cached(url: String): ImageBitmap? = synchronized(cache) { cache[url] }

private val ImageBitmap.byteSize: Long get() = width * height * 4L

private fun store(url: String, image: ImageBitmap) = synchronized(cache) {
    cache[url] = image
    var bytes = cache.values.sumOf { it.byteSize }
    val eldest = cache.values.iterator()
    // The newest image stays even if it exceeds the budget alone, so that it isn't downloaded again right away.
    while ((bytes > MAX_CACHE_BYTES || cache.size > MAX_CACHE_ENTRIES) && cache.size > 1) {
        bytes -= eldest.next().byteSize
        eldest.remove()
    }
}

private class Download {
    lateinit var image: Deferred<ImageBitmap?>
    var waiters = 0
    var started = false
}

// Downloads run here instead of in the caller, so that one caller leaving doesn't abort the download for the others.
private val downloads = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private val slots = Semaphore(8)

// Guarded by itself, as are the fields of its values.
private val pending = HashMap<String, Download>()

suspend fun loadPicture(url: String): ImageBitmap? {
    cached(url)?.let { return it }
    val download = synchronized(pending) { pending.getOrPut(url) { newDownload(url) }.also { it.waiters++ } }
    try {
        return download.image.await()
    } finally {
        synchronized(pending) {
            // Nobody waits anymore: leave the queue. A running download finishes and fills the cache.
            if (--download.waiters == 0 && !download.started) {
                download.image.cancel()
                pending.remove(url, download)
            }
        }
    }
}

private fun newDownload(url: String) = Download().also { download ->
    download.image = downloads.async(start = CoroutineStart.LAZY) {
        slots.withPermit {
            synchronized(pending) {
                ensureActive()
                download.started = true
            }
            cached(url) ?: download(url)?.also { store(url, it) }
        }
    }
    download.image.invokeOnCompletion { synchronized(pending) { pending.remove(url, download) } }
}

// Returns after the deadline at the latest, even if the server keeps the connection busy.
internal suspend fun download(url: String, deadlineMillis: Long = MAX_DOWNLOAD_MILLIS): ImageBitmap? {
    val connection = runCatching { URL(url).openConnection() as HttpURLConnection }.getOrNull() ?: return null
    val result = CompletableDeferred<ImageBitmap?>()
    // shortcut: a thread of its own, as some stalled reads (trickled chunk headers) can't be interrupted and it
    // then lives as long as the server keeps sending. Use an HTTP client with cancellation if that piles up.
    thread(isDaemon = true) { result.complete(runCatching { read(connection, deadlineMillis) }.getOrNull()) }
    return withTimeoutOrNull(deadlineMillis) { result.await() }.also {
        // disconnect() blocks while some reads are pending, so it must not be called on a coroutine thread.
        if (!result.isCompleted) thread(isDaemon = true) { connection.disconnect() }
    }
}

private fun read(connection: HttpURLConnection, deadlineMillis: Long): ImageBitmap? {
    connection.connectTimeout = CONNECT_TIMEOUT_MS
    connection.readTimeout = READ_TIMEOUT_MS
    val start = System.nanoTime()
    connection.connect()

    val bytes = connection.inputStream.use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            // Ends the thread of a trickled body, which nobody waits for after the deadline.
            if (output.size() > MAX_DOWNLOAD_BYTES || System.nanoTime() - start > deadlineMillis * 1_000_000) return null
        }
        output.toByteArray()
    }
    // A dropped connection ends the stream without an error, and a partial image would still decode.
    if (bytes.size < connection.contentLengthLong) return null

    val image = Image.makeFromEncoded(bytes)
    // A small file can decode to a huge bitmap.
    if (image.width.toLong() * image.height > MAX_IMAGE_PIXELS) return null
    return image.toComposeImageBitmap()
}
