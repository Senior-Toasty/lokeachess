package com.lokeachess.core.database.catalog

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException

/**
 * Opens a pre-packaged or file-backed SQLite database strictly in read-only mode off the main thread.
 * When reading from APK assets, copies once atomically to [Context.getNoBackupFilesDir].
 */
internal class ReadOnlyAssetDatabaseOpener(
    private val context: Context? = null,
    private val assetPath: String? = null,
    private val directFile: File? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : Closeable {
    private val mutex = Mutex()
    private var cachedDb: SQLiteDatabase? = null

    suspend fun isDatabaseAvailable(): Boolean = withContext(ioDispatcher) {
        try {
            mutex.withLock {
                openReadOnlyLocked()
                true
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun <T> withReadableDatabase(
        block: (SQLiteDatabase) -> T,
    ): Result<T> = withContext(ioDispatcher) {
        try {
            mutex.withLock {
                val db = openReadOnlyLocked()
                Result.success(block(db))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override fun close() {
        cachedDb?.let { db ->
            runCatching {
                if (db.isOpen) {
                    db.close()
                }
            }
        }
        cachedDb = null
    }

    private fun openReadOnlyLocked(): SQLiteDatabase {
        val existing = cachedDb
        if (existing != null && existing.isOpen) {
            return existing
        }

        val targetFile = resolveReadableFileLocked()
        val db = SQLiteDatabase.openDatabase(
            targetFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
        cachedDb = db
        return db
    }

    private fun resolveReadableFileLocked(): File {
        directFile?.let { file ->
            if (!file.isFile || file.length() <= 0L) {
                throw FileNotFoundException("SQLite catalog database not found at ${file.absolutePath}")
            }
            return file
        }

        val ctx = context ?: throw IllegalStateException("Android Context or File is required")
        val path = assetPath ?: throw IllegalStateException("Asset path is required")
        val catalogDir = File(ctx.noBackupFilesDir, "catalog")
        if (!catalogDir.exists() && !catalogDir.mkdirs()) {
            throw IllegalStateException("Failed to create catalog directory ${catalogDir.absolutePath}")
        }

        val fileName = path.substringAfterLast('/')
        val destination = File(catalogDir, fileName)
        val expectedSize = runCatching {
            ctx.assets.openFd(path).use { it.length }
        }.getOrNull()

        val alreadyExtracted = destination.isFile &&
            destination.length() > 0L &&
            (expectedSize == null || expectedSize <= 0L || destination.length() == expectedSize)

        if (alreadyExtracted) {
            return destination
        }

        val tempFile = File(catalogDir, "$fileName.tmp.${System.nanoTime()}")
        try {
            ctx.assets.open(path).use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                }
            }
            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("Failed replacing stale catalog DB at ${destination.absolutePath}")
            }
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
        return destination
    }

    companion object {
        fun escapeLikePattern(raw: String): String = buildString(raw.length) {
            for (ch in raw) {
                when (ch) {
                    '\\', '%', '_' -> {
                        append('\\')
                        append(ch)
                    }
                    else -> append(ch)
                }
            }
        }

        fun quoteIdentifier(identifier: String): String {
            require(identifier.isNotEmpty() && identifier.all { it.isLetterOrDigit() || it == '_' }) {
                "Unsafe SQLite identifier: $identifier"
            }
            return "\"$identifier\""
        }
    }
}
