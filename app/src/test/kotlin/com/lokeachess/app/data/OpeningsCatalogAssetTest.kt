package com.lokeachess.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.OpeningEntry
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer

/**
 * Checks the catalog that actually ships in the APK: `assets/data/chess_openings.db.xz`.
 *
 * The generator (`scripts/build_openings_db.py`) validates the PGN replay, the tree and the
 * keys before it writes anything; these tests re-derive the derived columns from the shipped
 * file so a hand-edited or stale asset cannot pass, and they drive the production queries to
 * prove the new schema stays compatible with `SqliteOpeningCatalog`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpeningsCatalogAssetTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: SQLiteDatabase

    @Before
    fun setUp() = runTest {
        // Extracting through the production catalog proves the shipped asset opens; the
        // extracted copy then gives these tests the raw SQL the catalog does not expose.
        val catalog = SqliteOpeningCatalog(context)
        try {
            catalog.allOpenings().getOrThrow()
        } finally {
            catalog.close()
        }
        val extracted = File(context.noBackupFilesDir, "catalog")
            .listFiles { file -> file.name.endsWith("chess_openings.db") }
            ?.single()
            ?: error("the shipped catalog was not extracted")
        database = SQLiteDatabase.openDatabase(
            extracted.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
    }

    @After
    fun tearDown() {
        database.close()
        File(context.noBackupFilesDir, "catalog").deleteRecursively()
    }

    @Test
    fun theSchemaKeepsTheColumnsTheCatalogSelects() {
        val columns = database.rawQuery("PRAGMA table_info(openings)", emptyArray()).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
        }
        assertEquals(
            listOf(
                "id", "eco", "eco_volume", "family", "variation", "name", "pgn", "uci", "epd",
                "plies", "pos_key", "parent_key", "search_key",
            ),
            columns,
        )
        // The five original columns come first and in their original order, which is what the
        // pre-Phase-2A file had; the catalog names its columns, so extra ones are harmless.
        assertEquals(listOf("eco", "name", "pgn", "uci", "epd"), columns.filter { it in ORIGINAL_COLUMNS })
        assertEquals("2", text("PRAGMA user_version"))
        assertEquals("ok", text("PRAGMA integrity_check"))
        assertEquals("0", text("PRAGMA freelist_count"))
        assertEquals(0, rowCount("PRAGMA foreign_key_check"))
    }

    @Test
    fun theIdsAreContiguousAndTheNamesAreTheSourceNames() {
        assertEquals(1, count("SELECT MIN(id) FROM openings"))
        assertEquals(ROW_COUNT, count("SELECT MAX(id) FROM openings"))
        assertEquals(ROW_COUNT, count("SELECT COUNT(DISTINCT id) FROM openings"))

        val names = database.rawQuery("SELECT name FROM openings", emptyArray()).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(names.sorted().joinToString("\n").toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
        assertEquals(meta("names_sha256"), digest)
    }

    @Test
    fun theShippedCatalogOpensThroughTheProductionCatalog() = runTest {
        val catalog = SqliteOpeningCatalog(context)
        try {
            val openings = catalog.allOpenings().getOrThrow()

            assertEquals(ROW_COUNT, openings.size)
            assertTrue(openings.all { it.eco.isNotEmpty() && it.name.isNotEmpty() })
            assertTrue(openings.all { it.uciMoves.isNotEmpty() && it.epd.isNotBlank() })
            assertEquals("A00", openings.first().eco)
        } finally {
            catalog.close()
        }
    }

    @Test
    fun theCatalogRecordsThePinnedSourceRevision() {
        assertEquals(REVISION, meta("source_revision"))
        assertEquals("https://github.com/lichess-org/chess-openings", meta("source_repository"))
        assertEquals("CC0-1.0", meta("source_licence"))
        assertEquals("2", meta("schema_version"))
        assertEquals("sha256-128", meta("position_key_algorithm"))
        assertEquals("placement side_to_move castling", meta("position_key_fields"))
        assertEquals("excluded", meta("en_passant_policy"))
        assertEquals("1.11.2", meta("source_python_chess"))
    }

    @Test
    fun theRowCountsMatchTheMetadata() {
        assertEquals(ROW_COUNT, count("SELECT COUNT(*) FROM openings"))
        assertEquals(ROW_COUNT.toString(), meta("row_count"))
        assertEquals(500, count("SELECT COUNT(DISTINCT eco) FROM openings"))
        assertEquals(149, count("SELECT COUNT(DISTINCT family) FROM openings"))
        assertEquals(20, count("SELECT COUNT(*) FROM openings WHERE plies = 1"))
    }

    @Test
    fun everyEcoVolumeIsTheFirstLetterOfItsCode() {
        assertEquals(
            0,
            count("SELECT COUNT(*) FROM openings WHERE eco_volume != substr(eco, 1, 1)"),
        )
        val volumes = database.rawQuery(
            "SELECT eco_volume, COUNT(*) FROM openings GROUP BY eco_volume ORDER BY eco_volume",
            emptyArray(),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getInt(1)) }
        }
        assertEquals(
            listOf("A" to 823, "B" to 781, "C" to 1250, "D" to 644, "E" to 367),
            volumes,
        )
        assertEquals("A=823,B=781,C=1250,D=644,E=367", meta("eco_volume_counts"))
    }

    @Test
    fun everyEcoCodeIsWellFormed() {
        val bad = database.rawQuery(
            "SELECT eco, name FROM openings WHERE eco NOT GLOB '[A-E][0-9][0-9]' OR LENGTH(eco) != 3",
            emptyArray(),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0) + " " + cursor.getString(1)) }
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun familyAndVariationRebuildTheName() {
        val bad = database.rawQuery(
            "SELECT name, family, variation FROM openings",
            emptyArray(),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    val family = cursor.getString(1)
                    val variation = if (cursor.isNull(2)) null else cursor.getString(2)
                    val rebuilt = if (variation == null) family else "$family: $variation"
                    if (rebuilt != name || family.isBlank()) add(name)
                }
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun pliesAndMoveSequencesAgree() {
        val bad = database.rawQuery(
            "SELECT name, plies, uci, pgn FROM openings",
            emptyArray(),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    val plies = cursor.getInt(1)
                    val moves = cursor.getString(2).split(' ')
                    val pgn = cursor.getString(3)
                    if (moves.size != plies ||
                        moves.any { !UCI.matches(it) } ||
                        pgn.isBlank() ||
                        pgn.count { it == '.' } < plies / 2
                    ) {
                        add("$name ($plies plies, ${moves.size} moves)")
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun everyPositionKeyIsTheHashOfItsOwnEpd() {
        val bad = database.rawQuery(
            "SELECT name, epd, pos_key, parent_key FROM openings",
            emptyArray(),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    val epd = cursor.getString(1)
                    val posKey = cursor.getBlob(2)
                    val parentKey = cursor.getBlob(3)
                    if (!posKey.contentEquals(positionKey(epd)) ||
                        parentKey.size != KEY_BYTES ||
                        parentKey.contentEquals(posKey)
                    ) {
                        add("$name -> $epd")
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun everyEpdIsAFourFieldPositionAndOnlyTheLegalCapturesCarryASquare() {
        val rows = database.rawQuery("SELECT name, epd FROM openings", emptyArray()).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1))
            }
        }
        val malformed = rows.filter { (_, epd) -> epd.split(' ').size != 4 }
        assertEquals(emptyList<Pair<String, String>>(), malformed)
        val withSquare = rows.filter { (_, epd) -> epd.split(' ')[3] != "-" }
        assertEquals(15, withSquare.size)
    }

    @Test
    fun exactEpdLookupsKeepTheEnPassantPairApart() = runTest {
        val catalog = SqliteOpeningCatalog(context)
        try {
            val withSquare = catalog.findByEpd(EN_PASSANT_EPD).getOrThrow()
            assertEquals(listOf("Van Geet Opening: Nowokunski Gambit"), withSquare.map { it.name })

            val withoutSquare = catalog.findByEpd(EN_PASSANT_EPD.replace(" e3", " -")).getOrThrow()
            assertEquals(
                listOf("King's Gambit Accepted: Mason-Keres Gambit"),
                withoutSquare.map { it.name },
            )
        } finally {
            catalog.close()
        }
    }

    @Test
    fun theLookupIndexesAreTheOnesTheQueriesUse() {
        assertEquals(
            "idx_openings_pos",
            searchedIndex("SELECT id FROM openings WHERE pos_key = X'00'"),
        )
        // The batch recognition lookup stays an index search, not a table scan.
        assertEquals(
            "idx_openings_pos",
            searchedIndex(
                "SELECT id FROM openings WHERE pos_key IN " +
                    "(X'00', X'01', X'02')",
            ),
        )
        assertEquals(
            "idx_openings_parent",
            searchedIndex("SELECT id FROM openings WHERE parent_key = X'00'"),
        )
        assertEquals("idx_openings_eco", searchedIndex("SELECT id FROM openings WHERE eco = 'B90'"))
        // `allOpenings` reads the eco index whole instead of the table and a temporary sort.
        assertEquals(
            "idx_openings_eco",
            indexInPlan("SELECT id FROM openings ORDER BY eco, name"),
        )
        // `findByEco`'s LIKE with a trailing COLLATE NOCASE defeats the optimisation, so it
        // scans; 0.28 ms for 3,865 rows is not worth changing a working query for.
        assertEquals(
            null,
            searchedIndex("SELECT id FROM openings WHERE eco LIKE 'B90%' ESCAPE '\\' COLLATE NOCASE"),
        )
        // A leading-wildcard LIKE cannot narrow rows with an index at all, which is why no
        // name index is shipped.
        assertEquals(null, searchedIndex("SELECT id FROM openings WHERE name LIKE '%sicil%'"))
    }

    @Test
    fun theOnlyDuplicatePositionIsTheKnownEnPassantPair() {
        val groups = database.rawQuery(
            "SELECT pos_key, COUNT(*) FROM openings GROUP BY pos_key HAVING COUNT(*) > 1",
            emptyArray(),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getBlob(0)) }
        }
        assertEquals(1, groups.size)
        val names = database.rawQuery(
            "SELECT name FROM openings WHERE hex(pos_key) = ? ORDER BY name",
            arrayOf(hex(groups.single())),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        assertEquals(
            listOf("King's Gambit Accepted: Mason-Keres Gambit", "Van Geet Opening: Nowokunski Gambit"),
            names,
        )
    }

    @Test
    fun everyOpeningOfTheStartPositionHasTheStartPositionAsParent() {
        val startKey = hex(positionKey(START_FEN))
        assertEquals(20, count("SELECT COUNT(*) FROM openings WHERE hex(parent_key) = ?", arrayOf(startKey)))
        assertEquals(
            0,
            count("SELECT COUNT(*) FROM openings WHERE plies = 1 AND hex(parent_key) != ?", arrayOf(startKey)),
        )
    }

    @Test
    fun theSearchKeyIsTheFoldedName() {
        val bad = database.rawQuery(
            "SELECT name, search_key FROM openings",
            emptyArray(),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    val key = cursor.getString(1)
                    if (key != fold(name) || !key.all { it.code < 128 } || key != key.lowercase()) {
                        add("$name -> $key (expected ${fold(name)})")
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), bad)
        assertEquals("kadas opening", fold("Kádas Opening"))
        assertEquals("ruy lopez morphy defense moller variation", fold("Ruy Lopez: Morphy Defense, Møller Variation"))
    }

    @Test
    fun theExistingQueriesStillWork() = runTest {
        val catalog = SqliteOpeningCatalog(context)
        try {
            val search = catalog.searchOpenings("sicilian", limit = 10).getOrThrow()
            assertTrue(search.isNotEmpty())
            assertTrue(search.all { it.name.contains("Sicilian", ignoreCase = true) || it.pgn.contains("c5") })

            val eco = catalog.findByEco("B9").getOrThrow()
            assertTrue(eco.isNotEmpty())
            assertTrue(eco.all { it.eco.startsWith("B9") })

            val prefix = catalog.findByUciPrefix(listOf("e2e4", "e7e5")).getOrThrow()
            assertTrue(prefix.any { it.name == "King's Pawn Game" })

            val byEpd = catalog.findByEpd(RUY_LOPEZ_EPD).getOrThrow()
            assertNotNull(byEpd.firstOrNull { it.name == "Ruy Lopez" })
        } finally {
            catalog.close()
        }
    }

    private fun planDetails(sql: String): List<String> =
        database.rawQuery("EXPLAIN QUERY PLAN $sql", emptyArray()).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(3)) }
        }

    /** The index a query narrows rows with, or null when it reads every row. */
    private fun searchedIndex(sql: String): String? =
        planDetails(sql).filter { it.startsWith("SEARCH") }
            .firstNotNullOfOrNull { INDEX_IN_PLAN.find(it)?.groupValues?.get(2) }

    /** The index a query reads through, whether it searches it or scans it whole. */
    private fun indexInPlan(sql: String): String? =
        planDetails(sql).firstNotNullOfOrNull { INDEX_IN_PLAN.find(it)?.groupValues?.get(2) }

    private fun rowCount(sql: String): Int = database.rawQuery(sql, emptyArray()).use { it.count }

    private fun text(sql: String): String =
        database.rawQuery(sql, emptyArray()).use { cursor ->
            cursor.moveToFirst()
            cursor.getString(0)
        }

    private fun meta(key: String): String =
        database.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { cursor ->
            assertTrue("meta key $key is missing", cursor.moveToFirst())
            cursor.getString(0)
        }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { byte -> "%02X".format(byte) }

    private fun count(sql: String, arguments: Array<String> = emptyArray()): Int =
        database.rawQuery(sql, arguments).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun positionKey(epd: String): ByteArray {
        val fields = epd.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        require(fields.size >= 3) { "not a position: $epd" }
        val digest = MessageDigest.getInstance("SHA-256").digest(fields.take(3).joinToString(" ").toByteArray())
        return digest.copyOf(KEY_BYTES)
    }

    private fun fold(name: String): String {
        val stripped = Normalizer.normalize(name, Normalizer.Form.NFD).replace(MARKS, "")
        val folded = buildString { stripped.forEach { append(FOLD[it] ?: it) } }
        return folded.lowercase()
            .map { if (it.isLetterOrDigit()) it else ' ' }
            .joinToString("")
            .split(WHITESPACE)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    private companion object {
        const val REVISION = "48a8c0e733facfdc9a3723fe882e51ec28014074"
        const val ROW_COUNT = 3865
        const val KEY_BYTES = 16
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -"
        const val RUY_LOPEZ_EPD = "r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq -"
        const val EN_PASSANT_EPD = "rnbqkbnr/pppp1ppp/8/8/4Pp2/2N5/PPPP2PP/R1BQKBNR b KQkq e3"
        val ORIGINAL_COLUMNS = setOf("eco", "name", "pgn", "uci", "epd")
        val INDEX_IN_PLAN = Regex("""USING (COVERING )?INDEX (\S+)""")
        val UCI = Regex("^[a-h][1-8][a-h][1-8][qrbn]?$")
        val WHITESPACE = Regex("\\s+")
        val MARKS = Regex("\\p{M}+")
        val FOLD = mapOf(
            'ø' to "o", 'æ' to "ae", 'œ' to "oe", 'ß' to "ss", 'đ' to "d", 'ð' to "d",
            'þ' to "th", 'ł' to "l", 'ı' to "i", 'ħ' to "h", 'ŋ' to "n", 'ŧ' to "t",
        )
    }
}
