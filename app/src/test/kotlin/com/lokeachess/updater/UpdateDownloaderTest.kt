package com.lokeachess.updater

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

class UpdateDownloaderTest {
    private val directory: File = Files.createTempDirectory("lokeachess-downloader").toFile()
    private var server: ServerSocket? = null
    private var thread: Thread? = null

    @After
    fun tearDown() {
        server?.close()
        thread?.interrupt()
        directory.deleteRecursively()
    }

    private fun startServer(handler: (requestLine: String, headers: Map<String, String>, socket: Socket) -> Unit): Int {
        val socket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        server = socket
        thread = Thread {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching {
                    client.use {
                        val reader = it.getInputStream().bufferedReader()
                        val requestLine = reader.readLine().orEmpty()
                        val headers = buildMap {
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                val index = line.indexOf(':')
                                if (index > 0) put(line.substring(0, index).trim().lowercase(), line.substring(index + 1).trim())
                            }
                        }
                        handler(requestLine, headers, it)
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        return socket.localPort
    }

    private fun writeResponse(socket: Socket, status: String, headers: Map<String, String>, body: ByteArray, length: Int = body.size) {
        val output = socket.getOutputStream()
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            headers.forEach { (key, value) -> append("$key: $value\r\n") }
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray())
        output.write(body, 0, length)
        output.flush()
    }

    @Test
    fun resumesAnInterruptedDownloadWithARangeRequest() = runBlocking {
        val content = ByteArray(128 * 1024) { (it % 251).toByte() }
        val half = content.size / 2
        val sawRange = AtomicBoolean(false)
        val port = startServer { _, headers, socket ->
            val range = headers["range"]
            if (range == null) {
                writeResponse(
                    socket,
                    "200 OK",
                    mapOf("Content-Length" to content.size.toString(), "Content-Type" to "application/octet-stream"),
                    content,
                    half,
                )
            } else {
                sawRange.set(true)
                val start = range.substringAfter("bytes=").substringBefore("-").toInt()
                val remaining = content.size - start
                writeResponse(
                    socket,
                    "206 Partial Content",
                    mapOf(
                        "Content-Length" to remaining.toString(),
                        "Content-Range" to "bytes $start-${content.lastIndex}/${content.size}",
                        "Content-Type" to "application/octet-stream",
                    ),
                    content.copyOfRange(start, content.size),
                )
            }
        }
        val destination = File(directory, "update.apk")
        val result = HttpUpdateDownloader(retries = 3, retryDelayMillis = 1L).download(
            url = "http://127.0.0.1:$port/app.apk",
            destination = destination,
            onProgress = {},
        )
        assertTrue(result.isSuccess)
        assertTrue(sawRange.get())
        assertTrue(destination.readBytes().contentEquals(content))
        assertFalse(File("${destination.path}.part").exists())
    }

    @Test
    fun offlineDownloadFailsWithoutThrowing() = runBlocking {
        val destination = File(directory, "offline.apk")
        val result = HttpUpdateDownloader(retries = 2, retryDelayMillis = 1L).download(
            url = "http://127.0.0.1:1/unreachable.apk",
            destination = destination,
            onProgress = {},
        )
        assertTrue(result.isFailure)
        assertFalse(destination.exists())
    }

    @Test
    fun checksumReadsTheSha256Asset() = runBlocking {
        val digest = "c".repeat(64)
        val body = "$digest  lokeachess-release.apk\n".toByteArray()
        val port = startServer { _, _, socket ->
            writeResponse(socket, "200 OK", mapOf("Content-Length" to body.size.toString()), body)
        }
        val text = HttpUpdateDownloader().readText("http://127.0.0.1:$port/checksum")
        assertTrue(text.isSuccess)
        assertEquals(digest, ReleaseAssets.parseChecksum(text.getOrThrow()))
    }

    @Test
    fun aPartialFromAnotherAssetIsNotResumed() = runBlocking {
        val content = ByteArray(64 * 1024) { (it % 97).toByte() }
        val sawRange = AtomicBoolean(false)
        val port = startServer { _, headers, socket ->
            if (headers["range"] != null) sawRange.set(true)
            writeResponse(
                socket,
                "200 OK",
                mapOf("Content-Length" to content.size.toString(), "Content-Type" to "application/octet-stream"),
                content,
            )
        }
        val destination = File(directory, "update.apk")
        File("${destination.path}.part").writeBytes(ByteArray(1024) { 7 })
        File("${destination.path}.part.meta").writeText("http://127.0.0.1:$port/old.apk\n1")

        val result = HttpUpdateDownloader(retries = 1, retryDelayMillis = 1L).download(
            url = "http://127.0.0.1:$port/app.apk",
            destination = destination,
            onProgress = {},
            expectedSizeBytes = content.size.toLong(),
        )

        assertTrue(result.isSuccess)
        assertFalse(sawRange.get())
        assertTrue(destination.readBytes().contentEquals(content))
        assertFalse(File("${destination.path}.part.meta").exists())
    }

    @Test
    fun aPartialWithoutAProvenanceSidecarIsDiscarded() = runBlocking {
        val content = ByteArray(32 * 1024) { (it % 13).toByte() }
        val sawRange = AtomicBoolean(false)
        val port = startServer { _, headers, socket ->
            if (headers["range"] != null) sawRange.set(true)
            writeResponse(
                socket,
                "200 OK",
                mapOf("Content-Length" to content.size.toString(), "Content-Type" to "application/octet-stream"),
                content,
            )
        }
        val destination = File(directory, "legacy.apk")
        File("${destination.path}.part").writeBytes(ByteArray(512) { 3 })

        val result = HttpUpdateDownloader(retries = 1, retryDelayMillis = 1L).download(
            url = "http://127.0.0.1:$port/app.apk",
            destination = destination,
            onProgress = {},
            expectedSizeBytes = content.size.toLong(),
        )

        assertTrue(result.isSuccess)
        assertFalse(sawRange.get())
        assertTrue(destination.readBytes().contentEquals(content))
    }
}
