package com.mikepenz.markdown.coil2

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class LoadPictureTest {

    private fun png(width: Int = 1, height: Int = 1): ByteArray = ByteArrayOutputStream()
        .also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY), "png", it) }
        .toByteArray()

    @Test
    fun downloadsAnImageOnceAndRejectsOversizedResponses() = runBlocking {
        val png = png()
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/image") { exchange ->
            requests.incrementAndGet()
            exchange.sendResponseHeaders(200, png.size.toLong())
            exchange.responseBody.use { it.write(png) }
        }
        // A valid image followed by padding, which decodes if it is read in full.
        server.createContext("/oversized") { exchange ->
            exchange.sendResponseHeaders(200, 0)
            runCatching {
                exchange.responseBody.use {
                    it.write(png)
                    it.write(ByteArray(11 * 1024 * 1024))
                }
            }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"

            val (first, second) = List(2) { async { loadPicture("$base/image") } }.awaitAll()

            assertNotNull(first)
            assertSame(first, second)
            assertSame(first, loadPicture("$base/image"))
            assertEquals(1, requests.get())
            assertNull(loadPicture("$base/oversized"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun rejectsHugeAndTruncatedImages() = runBlocking {
        val png = png()
        val huge = png(8192, 4097)
        val truncate = AtomicInteger(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/huge") { exchange ->
            exchange.sendResponseHeaders(200, huge.size.toLong())
            exchange.responseBody.use { it.write(huge) }
        }
        // The first response announces more than it sends.
        server.createContext("/truncated") { exchange ->
            exchange.sendResponseHeaders(200, png.size + truncate.getAndSet(0) * 100L)
            exchange.responseBody.write(png)
            exchange.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"

            assertNull(loadPicture("$base/huge"))
            assertNull(loadPicture("$base/truncated"))
            assertNotNull(loadPicture("$base/truncated"))
            Unit
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun givesUpOnTrickledResponsesAtTheDeadline() = runBlocking {
        listOf(
            "HTTP/1.1 200 OK\r\nX: ",
            // disconnect() can't interrupt this one.
            "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n1;x=",
        ).forEach { response ->
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                thread(isDaemon = true) {
                    runCatching {
                        server.accept().use { socket ->
                            socket.getInputStream().read(ByteArray(4096))
                            val output = socket.getOutputStream()
                            output.write(response.toByteArray())
                            repeat(100) {
                                output.write('a'.code)
                                Thread.sleep(100)
                            }
                        }
                    }
                }

                val time = measureTime { assertNull(download("http://127.0.0.1:${server.localPort}", 500)) }

                assertTrue(time < 5.seconds, "gave up after $time")
            }
        }
    }

    @Test
    fun abandonedLoadsLeaveTheQueue() = runBlocking {
        val png = png()
        val requests = AtomicInteger()
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/stalled") { exchange ->
            requests.incrementAndGet()
            release.await()
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.createContext("/image") { exchange ->
            exchange.sendResponseHeaders(200, png.size.toLong())
            exchange.responseBody.use { it.write(png) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val loads = List(24) { launch { loadPicture("$base/stalled/$it") } }
            while (requests.get() < 8) delay(10)

            loads.forEach { it.cancel() }
            loads.joinAll()
            release.countDown()

            assertNotNull(loadPicture("$base/image"))
            assertEquals(8, requests.get())
        } finally {
            release.countDown()
            server.stop(0)
            (server.executor as ExecutorService).shutdown()
        }
    }
}
