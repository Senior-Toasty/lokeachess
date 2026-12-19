package com.lokeachess.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.OpeningSearch
import com.lokeachess.core.chess.catalog.PositionKeys
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The explorer's catalogue queries against a real SQLite file with the shipped schema, so the
 * search ranking, the family grouping and the position lookups are exercised as SQL rather than
 * as Kotlin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OpeningCatalogueExplorerTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()
    private lateinit var catalog: SqliteOpeningCatalog

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val file = File(context.cacheDir, "explorer_${System.nanoTime()}.db").also { tempFiles += it }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE openings (
                    id INTEGER PRIMARY KEY,
                    eco TEXT NOT NULL,
                    eco_volume TEXT NOT NULL,
                    family TEXT NOT NULL,
                    variation TEXT,
                    name TEXT NOT NULL,
                    pgn TEXT NOT NULL,
                    uci TEXT NOT NULL,
                    epd TEXT NOT NULL,
                    plies INTEGER NOT NULL,
                    pos_key BLOB NOT NULL,
                    parent_key BLOB NOT NULL,
                    search_key TEXT NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_openings_pos ON openings (pos_key)")
            db.execSQL("CREATE INDEX idx_openings_parent ON openings (parent_key)")
            db.execSQL("CREATE INDEX idx_openings_eco ON openings (eco, name)")
            insertFixture(db)
        }
        catalog = SqliteOpeningCatalog(file)
    }

    @After
    fun tearDown() {
        catalog.close()
        tempFiles.forEach { it.delete() }
    }

    // ------------------------------------------------------------------ search

    @Test
    fun searchFindsOpeningsByPartialNameInAnyCase() = runTest {
        val results = catalog.searchCatalogue("sicilian").getOrThrow()
        assertEquals(listOf("Sicilian Defense", "Sicilian Defense: Najdorf Variation"), results.map { it.name })

        val upper = catalog.searchCatalogue("SICILIAN").getOrThrow()
        assertEquals(results.map { it.id }, upper.map { it.id })
    }

    @Test
    fun searchRanksTheFamilyItselfBeforeItsVariations() = runTest {
        val results = catalog.searchCatalogue("sicilian defense").getOrThrow()
        assertEquals("Sicilian Defense", results.first().name)
        assertEquals("Sicilian Defense: Najdorf Variation", results[1].name)
    }

    @Test
    fun searchIgnoresDiacriticsInBothDirections() = runTest {
        assertEquals(
            listOf("Réti Opening"),
            catalog.searchCatalogue("reti").getOrThrow().map { it.name },
        )
        assertEquals(
            listOf("Réti Opening"),
            catalog.searchCatalogue("Réti").getOrThrow().map { it.name },
        )
    }

    @Test
    fun searchIgnoresPunctuationAndSpacing() = runTest {
        val withApostrophe = catalog.searchCatalogue("Anderssen's").getOrThrow()
        val without = catalog.searchCatalogue("anderssens").getOrThrow()
        assertEquals(listOf("Anderssen's Opening"), withApostrophe.map { it.name })
        assertEquals(withApostrophe.map { it.id }, without.map { it.id })
    }

    @Test
    fun searchAcceptsTheOtherSpellingOfDefence() = runTest {
        assertEquals(
            listOf("Sicilian Defense"),
            catalog.searchCatalogue("Sicilian Defence").getOrThrow().take(1).map { it.name },
        )
    }

    @Test
    fun searchMatchesAnEcoCodeExactlyFirst() = runTest {
        val results = catalog.searchCatalogue("B90").getOrThrow()
        assertEquals("B90", results.first().eco)
        assertTrue(results.all { it.eco == "B90" })
    }

    @Test
    fun searchMatchesAnEcoPrefixAndAWholeVolume() = runTest {
        assertEquals(
            setOf("B90"),
            catalog.searchCatalogue("B9").getOrThrow().map { it.eco }.toSet(),
        )
        assertTrue(catalog.searchCatalogue("B").getOrThrow().all { it.ecoVolume == "B" })
        assertTrue(catalog.searchCatalogue("b").getOrThrow().isNotEmpty())
    }

    @Test
    fun searchOfSomethingAbsentIsEmptyNotAnError() = runTest {
        assertEquals(emptyList<Any>(), catalog.searchCatalogue("zzzz").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.searchCatalogue("").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.searchCatalogue("   ").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.searchCatalogue("!!!").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.searchCatalogue("F00").getOrThrow())
    }

    @Test
    fun searchPagesThroughTheResults() = runTest {
        val first = catalog.searchCatalogue("sicilian", limit = 1, offset = 0).getOrThrow()
        val second = catalog.searchCatalogue("sicilian", limit = 1, offset = 1).getOrThrow()
        assertEquals(1, first.size)
        assertEquals(1, second.size)
        assertTrue(first.single().id != second.single().id)
    }

    @Test
    fun searchKeepsWildcardCharactersLiteral() = runTest {
        // The fold drops "%" and "_", so a query full of them searches for nothing rather than
        // matching every row.
        assertEquals(emptyList<Any>(), catalog.searchCatalogue("%").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.searchCatalogue("_").getOrThrow())
    }

    // ----------------------------------------------------------------- browse

    @Test
    fun ecoVolumesCountEveryRowAndFamily() = runTest {
        val volumes = catalog.ecoVolumes().getOrThrow()
        assertEquals(listOf("A", "B", "D"), volumes.map { it.volume })
        val a = volumes.first { it.volume == "A" }
        assertEquals(4, a.openingCount)
        assertEquals(3, a.familyCount)
        assertEquals(8, volumes.sumOf { it.openingCount })
    }

    @Test
    fun familiesAreListedWithCountsAndCanBeFilteredByVolume() = runTest {
        val all = catalog.families().getOrThrow()
        assertEquals(
            listOf(
                "Amar Opening",
                "Anderssen's Opening",
                "Queen's Gambit Accepted",
                "Queen's Gambit Declined",
                "Réti Opening",
                "Sicilian Defense",
            ),
            all.map { it.family },
        )
        val sicilian = all.first { it.family == "Sicilian Defense" }
        assertEquals("B20", sicilian.eco)
        assertEquals(2, sicilian.openingCount)
        assertEquals(1, sicilian.variationCount)

        val volumeA = catalog.families(volume = "a").getOrThrow()
        assertEquals(listOf("Amar Opening", "Anderssen's Opening", "Réti Opening"), volumeA.map { it.family })
    }

    @Test
    fun familiesPageByOffset() = runTest {
        val page = catalog.families(limit = 2, offset = 2).getOrThrow()
        assertEquals(listOf("Queen's Gambit Accepted", "Queen's Gambit Declined"), page.map { it.family })
    }

    @Test
    fun familyOpeningsListTheMainLineFirst() = runTest {
        val rows = catalog.familyOpenings("Amar Opening").getOrThrow()
        assertEquals(listOf("Amar Opening", "Amar Opening: Paris Gambit"), rows.map { it.name })
        assertEquals("Main line", rows.first().variationLabel)
        assertEquals("Paris Gambit", rows[1].variationLabel)
        assertEquals(5, rows[1].moveCount)
    }

    @Test
    fun familyOpeningsOfAnUnknownFamilyAreEmpty() = runTest {
        assertEquals(emptyList<Any>(), catalog.familyOpenings("Not An Opening").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.familyOpenings("  ").getOrThrow())
    }

    @Test
    fun openingByIdReturnsTheRowAndItsNeighbours() = runTest {
        val najdorf = catalog.openingById(3).getOrThrow()!!
        assertEquals("Sicilian Defense: Najdorf Variation", najdorf.name)
        assertEquals("B90", najdorf.eco)
        assertEquals(10, najdorf.plies)
        assertEquals("B", najdorf.ecoVolume)
        assertEquals(10, najdorf.uciMoves.size)
        assertNull(catalog.openingById(9_999).getOrThrow())
    }

    // --------------------------------------------------------------- position

    @Test
    fun openingByMovesFindsTheStoredLineOrNothing() = runTest {
        val row = catalog.openingByMoves(listOf("E2E4", " c7c5 ")).getOrThrow()!!
        assertEquals("Sicilian Defense", row.name)
        assertNull(catalog.openingByMoves(listOf("e2e4", "c7c5", "g1f3")).getOrThrow())
        assertNull(catalog.openingByMoves(emptyList()).getOrThrow())
    }

    @Test
    fun openingsAtPositionReturnsEveryRowThatReachesIt() = runTest {
        val key = PositionKeys.of(QGD_EPD)!!
        val rows = catalog.openingsAtPosition(key).getOrThrow()
        assertEquals(2, rows.size)
        assertEquals(setOf("Queen's Gambit Declined", "Queen's Gambit Accepted: Old Variation"), rows.map { it.name }.toSet())
        // Same key, different en passant fields: the rows really are two move orders.
        assertTrue(rows.map { it.epd }.toSet().size == 2)
    }

    @Test
    fun openingsAtPositionOfAnUnknownKeyIsEmpty() = runTest {
        assertEquals(emptyList<Any>(), catalog.openingsAtPosition("0".repeat(32)).getOrThrow())
    }

    @Test
    fun anInvalidPositionKeyIsNotSentToSql() = runTest {
        assertEquals(emptyList<Any>(), catalog.openingsAtPosition("not-a-key").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.openingsAtPosition("' OR 1=1 --").getOrThrow())
        assertEquals(emptyList<Any>(), catalog.openingsAfterPosition("").getOrThrow())
    }

    @Test
    fun openingsAfterPositionListsTheNextMovesOfAStoredLine() = runTest {
        // The position one ply before the Najdorf row lists that row's last move.
        val beforeNajdorf = PositionKeys.of(
            EPDS.getValue("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3"),
        )!!
        val next = catalog.openingsAfterPosition(beforeNajdorf).getOrThrow()
        assertEquals(listOf("Sicilian Defense: Najdorf Variation"), next.map { it.name })
        assertEquals("a7a6", next.single().uciMoves.last())

        // A position nothing continues from is empty rather than an error.
        val qgd = PositionKeys.of(QGD_EPD)!!
        assertEquals(emptyList<Any>(), catalog.openingsAfterPosition(qgd).getOrThrow())
    }

    @Test
    fun theStartPositionOffersTheFirstMovesTheBookStores() = runTest {
        val start = PositionKeys.of(START_EPD)!!
        val firstMoves = catalog.openingsAfterPosition(start).getOrThrow()
        assertEquals(
            setOf("g1h3", "a2a3"),
            firstMoves.map { it.uciMoves.last() }.toSet(),
        )
        // 1. e4 has no one-ply row here, but the lines that continue from it are still found.
        val afterE4 = PositionKeys.of(EPDS.getValue("e2e4"))!!
        assertEquals(
            listOf("Sicilian Defense"),
            catalog.openingsAfterPosition(afterE4).getOrThrow().map { it.name },
        )
    }

    // ----------------------------------------------------------------- errors

    @Test
    fun aMissingDatabaseFailsTheResultInsteadOfThrowing() = runTest {
        val missing = SqliteOpeningCatalog(File(context.cacheDir, "absent_${System.nanoTime()}.db"))
        try {
            assertTrue(missing.searchCatalogue("sicilian").isFailure)
            assertTrue(missing.families().isFailure)
            assertTrue(missing.openingsAtPosition("0".repeat(32)).isFailure)
        } finally {
            missing.close()
        }
    }

    private fun insertFixture(db: SQLiteDatabase) {
        // (id, eco, family, variation, name, uci, epd)
        val rows = listOf(
            Row(1, "A00", "Amar Opening", null, "Amar Opening", "g1h3", AMAR_EPD),
            Row(2, "A00", "Amar Opening", "Paris Gambit", "Amar Opening: Paris Gambit", "g1h3 d7d5 g2g3 e7e5 f2f4", PARIS_EPD),
            Row(3, "B90", "Sicilian Defense", "Najdorf Variation", "Sicilian Defense: Najdorf Variation", "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6", NAJDORF_EPD),
            Row(4, "B20", "Sicilian Defense", null, "Sicilian Defense", "e2e4 c7c5", SICILIAN_EPD),
            Row(5, "A09", "Réti Opening", null, "Réti Opening", "g1f3 d7d5 c2c4", RETI_EPD),
            Row(6, "A00", "Anderssen's Opening", null, "Anderssen's Opening", "a2a3", ANDERSSEN_EPD),
            Row(7, "D30", "Queen's Gambit Declined", null, "Queen's Gambit Declined", "d2d4 d7d5 c2c4 e7e6", QGD_EPD),
            Row(8, "D20", "Queen's Gambit Accepted", "Old Variation", "Queen's Gambit Accepted: Old Variation", "c2c4 e7e6 d2d4 d7d5", QGD_TRANSPOSED_EPD),
        )
        for (row in rows) {
            val moves = row.uci.split(" ")
            val key = PositionKeys.of(row.epd)!!
            val parentKey = if (moves.size == 1) {
                PositionKeys.of(START_EPD)!!
            } else {
                PositionKeys.of(EPDS.getValue(moves.dropLast(1).joinToString(" ")))!!
            }
            db.execSQL(
                "INSERT INTO openings (id, eco, eco_volume, family, variation, name, pgn, uci, epd, " +
                    "plies, pos_key, parent_key, search_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf(
                    row.id,
                    row.eco,
                    row.eco.substring(0, 1),
                    row.family,
                    row.variation,
                    row.name,
                    row.name,
                    row.uci,
                    row.epd,
                    moves.size,
                    key.hexToBytes(),
                    parentKey.hexToBytes(),
                    OpeningSearch.fold(row.name),
                ),
            )
        }
    }

    private data class Row(
        val id: Int,
        val eco: String,
        val family: String,
        val variation: String?,
        val name: String,
        val uci: String,
        val epd: String,
    )

    private fun String.hexToBytes(): ByteArray = ByteArray(length / 2) { index ->
        substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }

    private companion object {
        const val START_EPD = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -"
        const val AMAR_EPD = "rnbqkbnr/pppppppp/8/8/8/7N/PPPPPPPP/RNBQKB1R b KQkq -"
        const val PARIS_EPD = "rnbqkbnr/ppp2ppp/8/3pp3/5P2/6PN/PPPPP2P/RNBQKB1R b KQkq f3"
        const val NAJDORF_EPD = "rnbqkb1r/1p2pppp/p2p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R w KQkq -"
        const val SICILIAN_EPD = "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq c6"
        const val RETI_EPD = "rnbqkbnr/ppp1pppp/8/3p4/2P5/5N2/PP1PPPPP/RNBQKB1R b KQkq c3"
        const val ANDERSSEN_EPD = "rnbqkbnr/pppppppp/8/8/8/P7/1PPPPPPP/RNBQKBNR b KQkq -"
        const val QGD_EPD = "rnbqkbnr/ppp2ppp/4p3/3p4/2PP4/8/PP2PPPP/RNBQKBNR w KQkq -"
        const val QGD_TRANSPOSED_EPD = "rnbqkbnr/ppp2ppp/4p3/3p4/2PP4/8/PP2PPPP/RNBQKBNR w KQkq d6"

        /** Every prefix of the fixture lines, so a row's parent key is a real position. */
        val EPDS = mapOf(
            "g1h3" to AMAR_EPD,
            "g1h3 d7d5" to "rnbqkbnr/ppp1pppp/8/3p4/8/7N/PPPPPPPP/RNBQKB1R w KQkq d6",
            "g1h3 d7d5 g2g3" to "rnbqkbnr/ppp1pppp/8/3p4/8/6PN/PPPPPP1P/RNBQKB1R b KQkq -",
            "g1h3 d7d5 g2g3 e7e5" to "rnbqkbnr/ppp2ppp/8/3pp3/8/6PN/PPPPPP1P/RNBQKB1R w KQkq e6",
            "e2e4" to "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3",
            "e2e4 c7c5" to SICILIAN_EPD,
            "e2e4 c7c5 g1f3" to "rnbqkbnr/pp1ppppp/8/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -",
            "e2e4 c7c5 g1f3 d7d6" to "rnbqkbnr/pp2pppp/3p4/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -",
            "e2e4 c7c5 g1f3 d7d6 d2d4" to "rnbqkbnr/pp2pppp/3p4/2p5/3PP3/5N2/PPP2PPP/RNBQKB1R b KQkq d3",
            "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4" to "rnbqkbnr/pp2pppp/3p4/8/3pP3/5N2/PPP2PPP/RNBQKB1R w KQkq -",
            "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4" to "rnbqkbnr/pp2pppp/3p4/8/3NP3/8/PPP2PPP/RNBQKB1R b KQkq -",
            "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6" to "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/8/PPP2PPP/RNBQKB1R w KQkq -",
            "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3" to "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R b KQkq -",
            "g1f3" to "rnbqkbnr/pppppppp/8/8/8/5N2/PPPPPPPP/RNBQKB1R b KQkq -",
            "g1f3 d7d5" to "rnbqkbnr/ppp1pppp/8/3p4/8/5N2/PPPPPPPP/RNBQKB1R w KQkq d6",
            "a2a3" to ANDERSSEN_EPD,
            "d2d4" to "rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq d3",
            "d2d4 d7d5" to "rnbqkbnr/ppp1pppp/8/3p4/3P4/8/PPP1PPPP/RNBQKBNR w KQkq d6",
            "d2d4 d7d5 c2c4" to "rnbqkbnr/ppp1pppp/8/3p4/2PP4/8/PP2PPPP/RNBQKBNR b KQkq c3",
            "c2c4" to "rnbqkbnr/pppppppp/8/8/2P5/8/PP1PPPPP/RNBQKBNR b KQkq c3",
            "c2c4 e7e6" to "rnbqkbnr/pppp1ppp/4p3/8/2P5/8/PP1PPPPP/RNBQKBNR w KQkq -",
            "c2c4 e7e6 d2d4" to "rnbqkbnr/pppp1ppp/4p3/8/2PP4/8/PP2PPPP/RNBQKBNR b KQkq d3",
        )
    }
}
