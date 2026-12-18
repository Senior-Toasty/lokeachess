package com.lokeachess.core.database.catalog

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tukaani.xz.XZInputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * Opens a pre-packaged or file-backed SQLite database strictly in read-only mode off the main thread.
 * When reading from APK assets, copies once atomically to [Context.getNoBackupFilesDir]. The
 * catalogs ship xz-compressed (`data/puzzles.db.xz`), which stores 13.6 MB of SQLite in 3.0 MB,
 * so the copy is also a decompression: it runs once per install, is keyed by the install stamp,
 * and is verified by the XZ stream's own checksum before the file is renamed into place. An
 * uncompressed asset with the plain name is still accepted, which keeps the opener usable for
 * small fixtures.
 */
internal class ReadOnlyAssetDatabaseOpener(
    private val context: Context? = null,
    private val assetPath: String? = null,
    private val directFile: File? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val openAsset: ((String) -> InputStream)? = null,
    private val installStamp: (() -> String)? = null,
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
        val destination = File(catalogDir, "${resolveInstallStamp(ctx)}-$fileName")
        if (destination.isFile && destination.length() > 0L) {
            return destination
        }

        val tempFile = File(catalogDir, "$fileName.tmp.${System.nanoTime()}")
        try {
            extractAsset(ctx, path, tempFile)
            if (tempFile.length() <= 0L) {
                throw IllegalStateException("Asset $path extracted to an empty file")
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
        removeOtherExtractions(catalogDir, fileName, destination)
        return destination
    }

    /**
     * Copies the asset to [target], decompressing it when the catalog ships as `$path.xz`.
     * The XZ stream carries a checksum over the whole payload, so a truncated or corrupted
     * asset fails here instead of producing a database that opens and returns wrong answers.
     */
    private fun extractAsset(ctx: Context, path: String, target: File) {
        val compressedPath = "$path$COMPRESSED_ASSET_SUFFIX"
        val compressed = openAssetOrNull(ctx, compressedPath)
        target.outputStream().use { output ->
            if (compressed != null) {
                compressed.use { input ->
                    XZInputStream(input, XZ_MEMORY_LIMIT_KIB).use { xz ->
                        xz.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
            } else {
                (openAsset?.invoke(path) ?: ctx.assets.open(path)).use { input ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            output.flush()
        }
    }

    private fun openAssetOrNull(ctx: Context, path: String): InputStream? = try {
        openAsset?.invoke(path) ?: ctx.assets.open(path)
    } catch (_: FileNotFoundException) {
        null
    }

    private fun resolveInstallStamp(ctx: Context): String {
        installStamp?.let { return it() }
        val apk = runCatching { File(ctx.applicationInfo.sourceDir) }.getOrNull()
        val modified = apk?.lastModified()?.takeIf { it > 0L } ?: return "current"
        return modified.toString()
    }

    private fun removeOtherExtractions(catalogDir: File, fileName: String, keep: File) {
        catalogDir.listFiles()
            ?.filter { it.isFile && it != keep && it.name.endsWith("-$fileName") }
            ?.forEach { runCatching { it.delete() } }
    }

    companion object {
        private const val COMPRESSED_ASSET_SUFFIX = ".xz"
        // The shipped catalogs use a 4 MiB dictionary; the cap only guards against an asset
        // that asks for an unreasonable allocation.
        private const val XZ_MEMORY_LIMIT_KIB = 64 * 1024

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
