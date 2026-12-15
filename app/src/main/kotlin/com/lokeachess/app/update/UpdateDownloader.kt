package com.lokeachess.app.update

import kotlinx.coroutines.Dispatchers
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
    ): Result<File>

    suspend fun readText(url: String): Result<String>
}

class HttpUpdateDownloader : UpdateDownloader {
    override suspend fun download(
        url: String,
        destination: File,
        onProgress: (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destination.parentFile?.mkdirs()
            val existing = destination.length().takeIf { it > 0 } ?: 0L
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Lokeachess-Android")
                if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IOException("Download returned HTTP $code")
                }
                val append = existing > 0 && code == HttpURLConnection.HTTP_PARTIAL
                val total = connection.contentLengthLong.takeIf { it > 0 }
                    ?.plus(if (append) existing else 0)
                    ?: 0L
                var written = if (append) existing else 0L
                FileOutputStream(destination, append).use { output ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                onProgress(((written * 100) / total).toInt().coerceIn(0, 100))
                            }
                        }
                    }
                }
                if (destination.length() == 0L) throw IOException("Downloaded file is empty")
                onProgress(100)
                destination
            } finally {
                connection.disconnect()
            }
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
