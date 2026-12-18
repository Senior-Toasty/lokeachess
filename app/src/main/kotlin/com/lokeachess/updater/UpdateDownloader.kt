package com.lokeachess.updater

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

interface UpdateDownloader {
    suspend fun download(
        url: String,
        destination: File,
        onProgress: (Int) -> Unit,
        expectedSizeBytes: Long? = null,
    ): Result<File>

    suspend fun readText(url: String): Result<String>
}

/**
 * Range-resume downloader adapted from the download engine in Orion Store
 * (https://github.com/RookieEnough/Orion-Store, GPL-3.0, Copyright (C) 2024-2026 RookieZ).
 * See NOTICE for the full attribution.
 */
class HttpUpdateDownloader(
    private val retries: Int = 3,
    private val retryDelayMillis: Long = 1_500L,
) : UpdateDownloader {
    override suspend fun download(
        url: String,
        destination: File,
        onProgress: (Int) -> Unit,
        expectedSizeBytes: Long?,
    ): Result<File> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        val part = File(destination.path + ".part")
        val meta = File(destination.path + ".part.meta")
        discardStalePartial(part, meta, url, expectedSizeBytes)
        repeat(retries.coerceAtLeast(1)) { attempt ->
            val result = runCatching { downloadOnce(url, part, onProgress) }
            if (result.isSuccess) {
                destination.parentFile?.mkdirs()
                if (destination.exists() && !destination.delete()) {
                    return@withContext Result.failure(IOException("Could not replace ${destination.name}"))
                }
                if (!part.renameTo(destination)) {
                    return@withContext Result.failure(IOException("Could not finish ${destination.name}"))
                }
                meta.delete()
                onProgress(100)
                return@withContext Result.success(destination)
            }
            val error = result.exceptionOrNull()
            lastError = error
            if (error is FatalDownloadException) return@withContext Result.failure(error)
            if (attempt < retries - 1) delay(retryDelayMillis * (attempt + 1))
        }
        Result.failure(lastError ?: IOException("Download failed"))
    }

    /**
     * A `.part` file may only be resumed when it came from the same asset. Without the
     * sidecar (or with a different one) the bytes are discarded, so a partially downloaded
     * build of another version can never be stitched onto the current one.
     */
    private fun discardStalePartial(part: File, meta: File, url: String, expectedSizeBytes: Long?) {
        val fingerprint = "$url\n${expectedSizeBytes ?: 0L}"
        val recorded = runCatching { meta.takeIf { it.exists() }?.readText()?.trim() }.getOrNull()
        if (recorded == null || recorded != fingerprint) {
            part.delete()
            runCatching { meta.writeText(fingerprint) }
        }
    }

    private fun downloadOnce(url: String, part: File, onProgress: (Int) -> Unit) {
        part.parentFile?.mkdirs()
        val existing = part.length().takeIf { it > 0L } ?: 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Lokeachess-Android")
            if (existing > 0L) setRequestProperty("Range", "bytes=$existing-")
        }
        try {
            val code = connection.responseCode
            if (code == 416) {
                part.delete()
                throw IOException("Download range was rejected; restarting")
            }
            if (code == 408 || code == 429 || code >= 500) {
                throw IOException("Download returned HTTP $code")
            }
            if (code !in 200..299) {
                throw FatalDownloadException("Download returned HTTP $code")
            }
            val append = existing > 0L && code == HttpURLConnection.HTTP_PARTIAL
            val total = connection.contentLengthLong.takeIf { it > 0L }
                ?.plus(if (append) existing else 0L)
            var written = if (append) existing else 0L
            FileOutputStream(part, append).use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total != null && total > 0L) {
                            onProgress(((written * 100L) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
            if (part.length() == 0L) throw FatalDownloadException("Downloaded file is empty")
            if (total != null && part.length() < total) {
                throw IOException("Download stopped at ${part.length()} of $total bytes")
            }
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun readText(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Lokeachess-Android")
            }
            try {
                if (connection.responseCode !in 200..299) {
                    throw IOException("Checksum request returned HTTP ${connection.responseCode}")
                }
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }

    private class FatalDownloadException(message: String) : IOException(message)
}

object Checksums {
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
