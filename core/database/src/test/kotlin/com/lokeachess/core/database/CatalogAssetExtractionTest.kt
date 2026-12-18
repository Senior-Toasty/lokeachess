package com.lokeachess.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.database.catalog.ReadOnlyAssetDatabaseOpener
import kotlinx.coroutines.test.runTest
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException

/**
 * The bundled catalogs ship xz-compressed, so the extracted copy is both a decompression and a
 * copy, keyed by the install stamp instead of the asset size. These tests drive the real
 * extraction with a real SQLite file and real XZ streams.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogAssetExtractionTest {

    private lateinit var context: Context
    private lateinit var source: File
    private lateinit var compressed: ByteArray
    private val assetOpens = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        source = File(context.cacheDir, "source_${System.nanoTime()}.db")
        SQLiteDatabase.openOrCreateDatabase(source, null).use { db ->
            db.execSQL("CREATE TABLE puzzles(id INTEGER PRIMARY KEY, fen TEXT)")
            db.execSQL("INSERT INTO puzzles (fen) VALUES ('8/8/8/8/8/8/8/K6k w - - 0 1')")
        }
        compressed = xz(source.readBytes())
    }

    @After
    fun tearDown() {
        source.delete()
        File(context.noBackupFilesDir, "catalog").deleteRecursively()
    }

    @Test
    fun aCompressedAssetIsExtractedOnceAndThenReused() = runTest {
        val opener = opener(stamp = "install-1")

        assertEquals(1L, opener.countPuzzles())
        assertEquals(1L, opener.countPuzzles())

        assertEquals(listOf("data/puzzles.db.xz"), assetOpens)
        val extracted = catalogDir().listFiles { file -> file.name.endsWith("puzzles.db") }!!.single()
        assertTrue(
            "the extracted catalog must be the decompressed bytes",
            extracted.readBytes().contentEquals(source.readBytes()),
        )
    }

    @Test
    fun anAppUpdateExtractsTheNewFileAndDropsTheOldCopy() = runTest {
        assertEquals(1L, opener(stamp = "install-1").countPuzzles())

        assertEquals(1L, opener(stamp = "install-2").countPuzzles())

        assertEquals(2, assetOpens.size)
        val copies = catalogDir().listFiles { file -> file.name.endsWith("puzzles.db") }.orEmpty()
        assertEquals(1, copies.size)
        assertTrue(copies.single().name.startsWith("install-2-"))
    }

    @Test
    fun anEmptyLeftoverCopyIsReplaced() = runTest {
        val first = opener(stamp = "install-1")
        assertEquals(1L, first.countPuzzles())
        catalogDir().listFiles { file -> file.name.endsWith("puzzles.db") }!!
            .single()
            .writeBytes(ByteArray(0))

        assertEquals(1L, opener(stamp = "install-1").countPuzzles())

        assertEquals(2, assetOpens.size)
    }

    @Test
    fun anUncompressedAssetIsStillAccepted() = runTest {
        val opener = ReadOnlyAssetDatabaseOpener(
            context = context,
            assetPath = "data/puzzles.db",
            openAsset = { path ->
                assetOpens += path
                if (path.endsWith(".xz")) throw FileNotFoundException(path)
                source.inputStream()
            },
            installStamp = { "install-1" },
        )

        assertEquals(1L, opener.countPuzzles())

        assertEquals(listOf("data/puzzles.db.xz", "data/puzzles.db"), assetOpens)
    }

    @Test
    fun aTruncatedCompressedAssetFailsAndLeavesNothingBehind() = runTest {
        val opener = ReadOnlyAssetDatabaseOpener(
            context = context,
            assetPath = "data/puzzles.db",
            openAsset = { path ->
                assetOpens += path
                if (path.endsWith(".xz")) {
                    compressed.copyOf(compressed.size / 2).inputStream()
                } else {
                    throw FileNotFoundException(path)
                }
            },
            installStamp = { "install-1" },
        )

        val result = opener.withReadableDatabase { 1L }

        assertTrue("a truncated asset must not open", result.isFailure)
        assertTrue(catalogDir().listFiles().orEmpty().isEmpty())
    }

    @Test
    fun aMissingAssetFailsWithoutAnExtractedCopy() = runTest {
        val opener = ReadOnlyAssetDatabaseOpener(
            context = context,
            assetPath = "data/puzzles.db",
            openAsset = { path -> throw FileNotFoundException(path) },
            installStamp = { "install-1" },
        )

        val result = opener.withReadableDatabase { 1L }

        assertTrue(result.isFailure)
        assertTrue(catalogDir().listFiles().orEmpty().isEmpty())
    }

    private fun catalogDir(): File = File(context.noBackupFilesDir, "catalog")

    private fun opener(stamp: String) = ReadOnlyAssetDatabaseOpener(
        context = context,
        assetPath = "data/puzzles.db",
        openAsset = { path ->
            assetOpens += path
            if (path.endsWith(".xz")) compressed.inputStream() else throw FileNotFoundException(path)
        },
        installStamp = { stamp },
    )

    private fun xz(bytes: ByteArray): ByteArray {
        val buffer = ByteArrayOutputStream()
        XZOutputStream(buffer, LZMA2Options(6)).use { it.write(bytes) }
        return buffer.toByteArray()
    }

    private suspend fun ReadOnlyAssetDatabaseOpener.countPuzzles(): Long =
        withReadableDatabase { db ->
            db.rawQuery("SELECT COUNT(*) FROM puzzles", null).use { cursor ->
                cursor.moveToFirst()
                cursor.getLong(0)
            }
        }.getOrThrow()
}
