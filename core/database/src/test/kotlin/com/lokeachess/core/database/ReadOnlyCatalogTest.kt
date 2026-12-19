package com.lokeachess.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.PositionKeys
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import com.lokeachess.core.database.catalog.SqlitePuzzleCatalog
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReadOnlyCatalogTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        tempFiles.forEach { it.delete() }
    }

    private fun createTempDbFile(name: String): File =
        File(context.cacheDir, "${name}_${System.nanoTime()}.db").also { tempFiles += it }

    @Test
    fun openingCatalogReadsExistingSchemaOnIoDispatcherInReadOnlyMode() = runTest {
        val dbFile = createTempDbFile("openings")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("""CREATE TABLE "openings"("eco" TEXT, "name" TEXT, "pgn" TEXT, "uci" TEXT, "epd" TEXT)""")
            db.execSQL(
                "INSERT INTO openings (eco, name, pgn, uci, epd) VALUES (?, ?, ?, ?, ?)",
                arrayOf(
                    "B00",
                    "King's Pawn",
                    "1. e4",
                    "e2e4",
                    "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
                ),
            )
            db.execSQL(
                "INSERT INTO openings (eco, name, pgn, uci, epd) VALUES (?, ?, ?, ?, ?)",
                arrayOf(
                    "B20",
                    "Sicilian Defense",
                    "1. e4 c5",
                    "e2e4 c7c5",
                    "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
                ),
            )
            db.execSQL(
                "INSERT INTO openings (eco, name, pgn, uci, epd) VALUES (?, ?, ?, ?, ?)",
                arrayOf(
                    "C50",
                    "Italian Game: 100% Classic",
                    "1. e4 e5 2. Nf3 Nc6 3. Bc4",
                    "e2e4 e7e5 g1f3 b8c6 f1c4",
                    "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq -",
                ),
            )
        }

        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "catalog-io-test") }
        val catalog = SqliteOpeningCatalog(dbFile, ioDispatcher = ioExecutor.asCoroutineDispatcher())
        try {
            val sicilian = catalog.searchOpenings("Sicilian").getOrThrow()
            assertEquals(1, sicilian.size)
            assertEquals("B20", sicilian.first().eco)
            assertEquals(listOf("e2e4", "c7c5"), sicilian.first().uciMoves)

            // LIKE wildcard character '%' must be escaped cleanly
            val percentMatch = catalog.searchOpenings("100%").getOrThrow()
            assertEquals(1, percentMatch.size)
            assertEquals("C50", percentMatch.first().eco)

            val byEco = catalog.findByEco("b").getOrThrow()
            assertEquals(listOf("B00", "B20"), byEco.map { it.eco })

            val byEpd = catalog.findByEpd("rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2").getOrThrow()
            assertEquals("B20", byEpd.single().eco)

            val byPrefix = catalog.findByUciPrefix(listOf("E2E4", "c7c5")).getOrThrow()
            assertEquals(1, byPrefix.size)
            assertEquals("Sicilian Defense", byPrefix.first().name)
        } finally {
            catalog.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun openingCatalogLooksPositionsUpByKeyInOneQuery() = runTest {
        val dbFile = createTempDbFile("openings_positions")
        val italian = "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq -"
        val sicilian = "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -"
        val italianKey = PositionKeys.of(italian)!!
        val sicilianKey = PositionKeys.of(sicilian)!!
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                """CREATE TABLE "openings"("eco" TEXT, "name" TEXT, "pgn" TEXT, "uci" TEXT, "epd" TEXT, """ +
                    """"plies" INTEGER, "pos_key" BLOB)""",
            )
            db.execSQL("CREATE INDEX idx_openings_pos ON openings(pos_key)")
            db.execSQL(
                "INSERT INTO openings (eco, name, pgn, uci, epd, plies, pos_key) " +
                    "VALUES (?, ?, ?, ?, ?, ?, X'$italianKey')",
                arrayOf("C50", "Italian Game", "1. e4 e5 2. Nf3 Nc6 3. Bc4", "e2e4 e7e5 g1f3 b8c6 f1c4", italian, 5),
            )
            db.execSQL(
                "INSERT INTO openings (eco, name, pgn, uci, epd, plies, pos_key) " +
                    "VALUES (?, ?, ?, ?, ?, ?, X'$sicilianKey')",
                arrayOf("B20", "Sicilian Defense", "1. e4 c5", "e2e4 c7c5", sicilian, 2),
            )
        }

        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "catalog-pos-test") }
        val catalog = SqliteOpeningCatalog(dbFile, ioDispatcher = ioExecutor.asCoroutineDispatcher())
        try {
            val matches = catalog.findByPositionKeys(listOf(italianKey, sicilianKey)).getOrThrow()
            assertEquals(listOf("Sicilian Defense", "Italian Game"), matches.map { it.name })
            assertEquals(listOf(2, 5), matches.map { it.plies })
            assertEquals(listOf("B20", "C50"), matches.map { it.eco })
            assertEquals(listOf("e2e4 c7c5", "e2e4 e7e5 g1f3 b8c6 f1c4"), matches.map { it.uciMoves.joinToString(" ") })
            assertEquals(italianKey, matches.last().posKey)

            // Keys the catalog does not hold simply do not come back.
            assertTrue(catalog.findByPositionKeys(listOf("0".repeat(32))).getOrThrow().isEmpty())
            assertTrue(catalog.findByPositionKeys(emptyList()).getOrThrow().isEmpty())
            // Anything that is not a key is dropped before it can reach the SQL text.
            assertTrue(
                catalog.findByPositionKeys(listOf("'; DROP TABLE openings; --", "XYZ", italianKey.uppercase() + "0"))
                    .getOrThrow()
                    .isEmpty(),
            )
            assertEquals(2, catalog.allOpenings().getOrThrow().size)
        } finally {
            catalog.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun puzzleCatalogFailsCleanlyWhenMissingAndSupportsExistingSchemas() = runTest {
        val missingFile = File(context.cacheDir, "missing_puzzles_${System.nanoTime()}.db")
        val missingCatalog = SqlitePuzzleCatalog(missingFile)
        assertFalse(missingCatalog.isAvailable())
        val missingResult = missingCatalog.findPuzzles()
        assertTrue(missingResult.isFailure)
        assertTrue(missingResult.exceptionOrNull() is FileNotFoundException)
        missingCatalog.close()

        val puzzleDb = createTempDbFile("puzzles")
        SQLiteDatabase.openOrCreateDatabase(puzzleDb, null).use { db ->
            db.execSQL(
                "CREATE TABLE puzzles (puzzle_id TEXT PRIMARY KEY, fen TEXT NOT NULL, moves TEXT NOT NULL, " +
                    "rating INTEGER, popularity INTEGER, themes TEXT, opening_tags TEXT)",
            )
            db.execSQL(
                "INSERT INTO puzzles VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf("pz001", "8/8/8/8/8/8/4K3/4k2R w - - 0 1", "h1h8", 1200, 90, "mate mateIn1", "Endgame"),
            )
            db.execSQL(
                "INSERT INTO puzzles VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf("pz002", "4k3/8/8/8/8/8/4Q3/4K3 w - - 0 1", "e2e7", 1650, 85, "fork pinning", "Sicilian_Defense"),
            )
            db.execSQL(
                "INSERT INTO puzzles VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf("pz003", "4k3/8/8/8/8/8/4R3/4K3 w - - 0 1", "e2e8", 1800, 95, "pin skewer", "Italian_Game"),
            )
        }

        val catalog = SqlitePuzzleCatalog(puzzleDb)
        try {
            assertTrue(catalog.isAvailable())

            val byId = catalog.getPuzzleById("pz001").getOrThrow()
            assertNotNull(byId)
            assertEquals(listOf("h1h8"), byId!!.movesUci)
            assertEquals(listOf("mate", "mateIn1"), byId.themes)
            assertNull(catalog.getPuzzleById("missing").getOrThrow())

            // Exact token theme match: "pin" should match pz003 ("pin"), not pz002 ("pinning")
            val pinPuzzles = catalog.findPuzzles(minRating = 1500, maxRating = 2000, theme = "pin").getOrThrow()
            assertEquals(listOf("pz003"), pinPuzzles.map { it.puzzleId })

            val themes = catalog.listThemes().getOrThrow()
            assertEquals(listOf("fork", "mate", "mateIn1", "pin", "pinning", "skewer"), themes)

            val random = catalog.getRandomPuzzle(minRating = 1100, maxRating = 1300).getOrThrow()
            assertEquals("pz001", random?.puzzleId)
        } finally {
            catalog.close()
        }
    }
    @Test
    fun puzzleCatalogReadsThemesFromJoinTables() = runTest {
        val puzzleDb = createTempDbFile("puzzles_join")
        SQLiteDatabase.openOrCreateDatabase(puzzleDb, null).use { db ->
            db.execSQL("CREATE TABLE puzzles (id INTEGER PRIMARY KEY, fen TEXT NOT NULL, moves TEXT NOT NULL, rating INTEGER, popularity INTEGER)")
            db.execSQL("CREATE TABLE themes (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE)")
            db.execSQL("CREATE TABLE puzzle_themes (puzzle_id INTEGER NOT NULL, theme_id INTEGER NOT NULL, PRIMARY KEY (puzzle_id, theme_id))")
            db.execSQL("INSERT INTO puzzles VALUES (1, '8/8/8/8/8/8/4K3/4k2R w - - 0 1', 'h1h8', 1200, 90)")
            db.execSQL("INSERT INTO puzzles VALUES (2, '4k3/8/8/8/8/8/4Q3/4K3 w - - 0 1', 'e2e7', 1650, 85)")
            db.execSQL("INSERT INTO themes VALUES (1, 'mateIn1')")
            db.execSQL("INSERT INTO themes VALUES (2, 'pin')")
            db.execSQL("INSERT INTO themes VALUES (3, 'endgame')")
            db.execSQL("INSERT INTO puzzle_themes VALUES (1, 1)")
            db.execSQL("INSERT INTO puzzle_themes VALUES (1, 3)")
            db.execSQL("INSERT INTO puzzle_themes VALUES (2, 2)")
        }

        val catalog = SqlitePuzzleCatalog(puzzleDb)
        try {
            assertEquals(listOf("endgame", "mateIn1", "pin"), catalog.listThemes().getOrThrow())

            val pinned = catalog.findPuzzles(theme = "pin").getOrThrow()
            assertEquals(listOf("2"), pinned.map { it.puzzleId })
            assertEquals(listOf("pin"), pinned.single().themes)

            val mate = catalog.findPuzzles(theme = "mateIn1").getOrThrow()
            assertEquals(listOf("1"), mate.map { it.puzzleId })
            assertEquals(listOf("endgame", "mateIn1"), mate.single().themes.sorted())

            val random = catalog.getRandomPuzzle(theme = "endgame").getOrThrow()
            assertEquals("1", random?.puzzleId)
            assertEquals(listOf("endgame", "mateIn1"), random!!.themes.sorted())
        } finally {
            catalog.close()
        }
    }



}
