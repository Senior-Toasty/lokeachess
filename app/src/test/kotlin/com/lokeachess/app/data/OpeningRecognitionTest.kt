package com.lokeachess.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.CatalogOpeningRecognizer
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningPositionMatch
import com.lokeachess.core.chess.catalog.RecognizedOpening
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import com.lokeachess.core.rust.ChessVariant
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Recognition against the catalog that ships in the APK.
 *
 * The FEN lists are real games (positions from a rules engine, en passant written the way the
 * core writes it), so these tests cover what a player's move list actually produces rather than
 * catalog rows fed back into the recognizer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpeningRecognitionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var catalog: SqliteOpeningCatalog
    private lateinit var recognizer: CatalogOpeningRecognizer

    @Before
    fun setUp() {
        catalog = SqliteOpeningCatalog(context)
        recognizer = CatalogOpeningRecognizer(catalog)
    }

    @After
    fun tearDown() {
        catalog.close()
    }

    private suspend fun recognize(fens: List<String>, variant: ChessVariant = ChessVariant.STANDARD) =
        recognizer.recognize(fens, variant).getOrThrow()

    @Test
    fun theOpeningsPlayersExpectAreNamed() = runTest {
        val expected = listOf(
            Triple(ITALIAN, "C50", "Italian Game"),
            Triple(RUY_LOPEZ, "C60", "Ruy Lopez"),
            Triple(SICILIAN, "B50", "Sicilian Defense"),
            Triple(QGD, "D35", "Queen's Gambit Declined: Normal Defense"),
            Triple(FRENCH, "C00", "French Defense"),
            Triple(CARO_KANN, "B12", "Caro-Kann Defense"),
            Triple(KID, "E70", "King's Indian Defense: Normal Variation"),
            Triple(NAJDORF, "B90", "Sicilian Defense: Najdorf Variation"),
        )
        for ((fens, eco, name) in expected) {
            val opening = recognize(fens)!!
            assertEquals(name, opening.name)
            assertEquals(eco, opening.eco)
            assertEquals(fens.lastIndex, opening.matchedPly)
            assertTrue("$name should be in book", opening.inBook)
        }
    }

    @Test
    fun theDeepestNamedPositionWins() = runTest {
        // Same game, three depths: each one is the deepest name the book has for that position.
        assertEquals("B20", recognize(SICILIAN.take(3))!!.eco)
        assertEquals("B50", recognize(SICILIAN.take(5))!!.eco)
        assertEquals("B50", recognize(SICILIAN)!!.eco)
        assertEquals("B90", recognize(NAJDORF)!!.eco)
        assertEquals("Sicilian Defense: Najdorf Variation", recognize(NAJDORF)!!.name)
    }

    @Test
    fun transposedLinesGetTheSameName() = runTest {
        // King's Indian via the English move order, and via 1.d4.
        assertEquals(KID.last(), KID_ENGLISH_ORDER.last())
        val direct = recognize(KID)!!
        val english = recognize(KID_ENGLISH_ORDER)!!
        assertEquals(direct.name, english.name)
        assertEquals("E70", english.eco)

        // Queen's Gambit Declined reached with the knight first and with the pawn first.
        assertEquals(QGD_KNIGHT_ORDER.last(), QGD_PAWN_ORDER.last())
        assertEquals(recognize(QGD_KNIGHT_ORDER)!!.name, recognize(QGD_PAWN_ORDER)!!.name)
        assertEquals("D35", recognize(QGD_PAWN_ORDER)!!.eco)
    }

    @Test
    fun aGameThatLeavesTheBookKeepsTheLastName() = runTest {
        val opening = recognize(OFF_BOOK)!!
        assertEquals("Italian Game: Anti-Fried Liver Defense", opening.name)
        assertEquals(6, opening.matchedPly)
        assertFalse("the last position is not in the book", opening.inBook)
    }

    @Test
    fun positionsOutsideTheBookAreNotNamed() = runTest {
        assertNull(recognize(listOf(START)))
        assertNull(recognize(emptyList()))
        assertNull(recognize(listOf("8/8/8/4k3/8/8/4P3/4K3 w - -")))
        assertNull(recognize(listOf("not a position")))
    }

    @Test
    fun aGameFromACustomStartPositionIsNamedOnceItReachesTheBook() = runTest {
        // The game begins after 1.e4, so its first FEN is already a named position.
        val start = recognize(listOf(SICILIAN[1]), ChessVariant.FROM_POSITION)!!
        assertEquals("B00", start.eco)
        assertEquals("King's Pawn Game", start.name)
        assertEquals(0, start.matchedPly)

        // And a game that only reaches the book on its second position is still named.
        val opening = recognize(SICILIAN.drop(1).take(2), ChessVariant.FROM_POSITION)!!
        assertEquals("B20", opening.eco)
        assertEquals(1, opening.matchedPly)
        assertTrue(opening.inBook)
    }

    @Test
    fun variantsThatAreNotChessAreNotNamed() = runTest {
        assertNull(recognize(NAJDORF, ChessVariant.CHESS960))
        assertNull(recognize(NAJDORF, ChessVariant.CRAZYHOUSE))
        assertNull(recognize(NAJDORF, ChessVariant.DUCK_CHESS))
    }

    @Test
    fun castlingRightsArePartOfThePosition() = runTest {
        val inBook = recognize(ITALIAN)!!
        assertEquals("C50", inBook.eco)

        val withoutRights = ITALIAN.dropLast(1) + ITALIAN.last().replace(" b KQkq ", " b - ")
        val fallback = recognize(withoutRights)!!
        assertEquals("C44", fallback.eco)
        assertEquals(4, fallback.matchedPly)
        assertFalse(fallback.inBook)

        // A typed FEN may list the rights in another order; that is the same position.
        val reordered = ITALIAN.dropLast(1) + ITALIAN.last().replace(" b KQkq ", " b qkQK ")
        assertEquals("C50", recognize(reordered)!!.eco)
    }

    @Test
    fun theOnePositionTheKeyMergesIsToldApartByEnPassant() = runTest {
        // `pos_key` drops the en passant square, so these two gambits share a key. The game's
        // own en passant field decides which name is right.
        val vanGeet = recognize(VAN_GEET)!!
        val masonKeres = recognize(MASON_KERES)!!
        assertEquals("A00", vanGeet.eco)
        assertEquals("Van Geet Opening: Nowokunski Gambit", vanGeet.name)
        assertEquals("C33", masonKeres.eco)
        assertEquals("King's Gambit Accepted: Mason-Keres Gambit", masonKeres.name)
        assertTrue(vanGeet.alternatives.isEmpty())
    }

    @Test
    fun undoAndRedoAreAnsweredFromTheShorterAndLongerLine() = runTest {
        assertEquals("B90", recognize(NAJDORF)!!.eco)
        val afterUndo = recognize(NAJDORF.take(5))!!
        assertEquals("B50", afterUndo.eco)
        assertEquals(4, afterUndo.matchedPly)
        assertEquals("B90", recognize(NAJDORF)!!.eco)
    }

    @Test
    fun everyMoveCostsAtMostOneLookupBecauseAnswersAreCached() = runTest {
        val counting = CountingCatalog(catalog)
        val caching = CatalogOpeningRecognizer(counting)

        for (ply in 1..NAJDORF.lastIndex) {
            caching.recognize(NAJDORF.take(ply + 1)).getOrThrow()
        }
        // The first call asks for the whole prefix at once; every later move asks for one key.
        assertEquals(NAJDORF.lastIndex, counting.queries)
        assertEquals(NAJDORF.lastIndex + 1, counting.keys.sum())

        caching.recognize(NAJDORF).getOrThrow()
        assertEquals("a repeated classification is free", NAJDORF.lastIndex, counting.queries)
    }

    @Test
    fun theCacheDoesNotHideANewerAnswer() = runTest {
        // Warm the cache, then ask for the same game one ply shorter: the answer must follow
        // the FEN list, not the cache.
        recognize(NAJDORF)
        val shorter = recognize(NAJDORF.take(9))!!
        assertEquals("Sicilian Defense: Modern Variations, Main Line", shorter.name)
        assertEquals(8, shorter.matchedPly)
    }

    private class CountingCatalog(private val delegate: OpeningCatalog) : OpeningCatalog by delegate {
        var queries = 0
        val keys = mutableListOf<Int>()

        override suspend fun findByPositionKeys(
            posKeys: List<String>,
            limit: Int,
        ): Result<List<OpeningPositionMatch>> {
            queries++
            keys += posKeys.size
            return delegate.findByPositionKeys(posKeys, limit)
        }

    }

    private companion object {
        const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -"

        val ITALIAN = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq -",
        )

        val RUY_LOPEZ = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq -",
        )

        val SICILIAN = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pp1ppppp/8/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -",
            "rnbqkbnr/pp2pppp/3p4/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -",
            "rnbqkbnr/pp2pppp/3p4/2p5/3PP3/5N2/PPP2PPP/RNBQKB1R b KQkq -",
        )

        val NAJDORF = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pp1ppppp/8/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -",
            "rnbqkbnr/pp2pppp/3p4/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -",
            "rnbqkbnr/pp2pppp/3p4/2p5/3PP3/5N2/PPP2PPP/RNBQKB1R b KQkq -",
            "rnbqkbnr/pp2pppp/3p4/8/3pP3/5N2/PPP2PPP/RNBQKB1R w KQkq -",
            "rnbqkbnr/pp2pppp/3p4/8/3NP3/8/PPP2PPP/RNBQKB1R b KQkq -",
            "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/8/PPP2PPP/RNBQKB1R w KQkq -",
            "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R b KQkq -",
            "rnbqkb1r/1p2pppp/p2p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R w KQkq -",
        )

        val QGD = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/ppp1pppp/8/3p4/3P4/8/PPP1PPPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/ppp1pppp/8/3p4/2PP4/8/PP2PPPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/ppp2ppp/4p3/3p4/2PP4/8/PP2PPPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/ppp2ppp/4p3/3p4/2PP4/2N5/PP2PPPP/R1BQKBNR b KQkq -",
            "rnbqkb1r/ppp2ppp/4pn2/3p4/2PP4/2N5/PP2PPPP/R1BQKBNR w KQkq -",
        )

        val FRENCH = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/4p3/8/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/4p3/8/3PP3/8/PPP2PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/ppp2ppp/4p3/3p4/3PP3/8/PPP2PPP/RNBQKBNR w KQkq -",
        )

        val CARO_KANN = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pp1ppppp/2p5/8/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pp1ppppp/2p5/8/3PP3/8/PPP2PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pp2pppp/2p5/3p4/3PP3/8/PPP2PPP/RNBQKBNR w KQkq -",
        )

        val KID = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq -",
            "rnbqkb1r/pppppppp/5n2/8/3P4/8/PPP1PPPP/RNBQKBNR w KQkq -",
            "rnbqkb1r/pppppppp/5n2/8/2PP4/8/PP2PPPP/RNBQKBNR b KQkq -",
            "rnbqkb1r/pppppp1p/5np1/8/2PP4/8/PP2PPPP/RNBQKBNR w KQkq -",
            "rnbqkb1r/pppppp1p/5np1/8/2PP4/2N5/PP2PPPP/R1BQKBNR b KQkq -",
            "rnbqk2r/ppppppbp/5np1/8/2PP4/2N5/PP2PPPP/R1BQKBNR w KQkq -",
            "rnbqk2r/ppppppbp/5np1/8/2PPP3/2N5/PP3PPP/R1BQKBNR b KQkq -",
            "rnbqk2r/ppp1ppbp/3p1np1/8/2PPP3/2N5/PP3PPP/R1BQKBNR w KQkq -",
        )

        val KID_ENGLISH_ORDER = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/2P5/8/PP1PPPPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppppp1p/6p1/8/2P5/8/PP1PPPPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppppp1p/6p1/8/2PP4/8/PP2PPPP/RNBQKBNR b KQkq -",
            "rnbqk1nr/ppppppbp/6p1/8/2PP4/8/PP2PPPP/RNBQKBNR w KQkq -",
            "rnbqk1nr/ppppppbp/6p1/8/2PP4/2N5/PP2PPPP/R1BQKBNR b KQkq -",
            "rnbqk1nr/ppp1ppbp/3p2p1/8/2PP4/2N5/PP2PPPP/R1BQKBNR w KQkq -",
            "rnbqk1nr/ppp1ppbp/3p2p1/8/2PPP3/2N5/PP3PPP/R1BQKBNR b KQkq -",
            "rnbqk2r/ppp1ppbp/3p1np1/8/2PPP3/2N5/PP3PPP/R1BQKBNR w KQkq -",
        )

        val QGD_KNIGHT_ORDER = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq -",
            "rnbqkb1r/pppppppp/5n2/8/3P4/8/PPP1PPPP/RNBQKBNR w KQkq -",
            "rnbqkb1r/pppppppp/5n2/8/2PP4/8/PP2PPPP/RNBQKBNR b KQkq -",
            "rnbqkb1r/pppp1ppp/4pn2/8/2PP4/8/PP2PPPP/RNBQKBNR w KQkq -",
            "rnbqkb1r/pppp1ppp/4pn2/8/2PP4/2N5/PP2PPPP/R1BQKBNR b KQkq -",
            "rnbqkb1r/ppp2ppp/4pn2/3p4/2PP4/2N5/PP2PPPP/R1BQKBNR w KQkq -",
        )

        val QGD_PAWN_ORDER = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/2P5/8/PP1PPPPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/4p3/8/2P5/8/PP1PPPPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/4p3/8/2P5/2N5/PP1PPPPP/R1BQKBNR b KQkq -",
            "rnbqkb1r/pppp1ppp/4pn2/8/2P5/2N5/PP1PPPPP/R1BQKBNR w KQkq -",
            "rnbqkb1r/pppp1ppp/4pn2/8/2PP4/2N5/PP2PPPP/R1BQKBNR b KQkq -",
            "rnbqkb1r/ppp2ppp/4pn2/3p4/2PP4/2N5/PP2PPPP/R1BQKBNR w KQkq -",
        )

        val VAN_GEET = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/8/2N5/PPPPPPPP/R1BQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/8/2N5/PPPPPPPP/R1BQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/5P2/2N5/PPPPP1PP/R1BQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/8/5p2/2N5/PPPPP1PP/R1BQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/8/4Pp2/2N5/PPPP2PP/R1BQKBNR b KQkq e3",
        )

        val MASON_KERES = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4PP2/8/PPPP2PP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/8/4Pp2/8/PPPP2PP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/8/4Pp2/2N5/PPPP2PP/R1BQKBNR b KQkq -",
        )

        val OFF_BOOK = listOf(
            START,
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq -",
            "r1bqkbnr/pppp1pp1/2n4p/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq -",
            "r1bqkbnr/pppp1pp1/2n4p/4p3/2B1P3/3P1N2/PPP2PPP/RNBQK2R b KQkq -",
            "r1bqkbnr/1ppp1pp1/p1n4p/4p3/2B1P3/3P1N2/PPP2PPP/RNBQK2R w KQkq -",
            "r1bqkbnr/1ppp1pp1/p1n4p/4p3/2B1P3/2PP1N2/PP3PPP/RNBQK2R b KQkq -",
            "r1bqkbnr/2pp1pp1/ppn4p/4p3/2B1P3/2PP1N2/PP3PPP/RNBQK2R w KQkq -",
        )
    }
}
