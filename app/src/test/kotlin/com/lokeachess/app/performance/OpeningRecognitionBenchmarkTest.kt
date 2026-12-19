package com.lokeachess.app.performance

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.CatalogOpeningRecognizer
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Recognition cost on the shipped catalog, next to the line lookup it replaces on the analysis
 * screen. The printed numbers are the point; the assertions guard behaviour and only fail on a
 * regression of an order of magnitude.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpeningRecognitionBenchmarkTest {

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

    private suspend fun timeMicros(block: suspend () -> Unit): Double {
        val start = System.nanoTime()
        block()
        return (System.nanoTime() - start) / 1_000.0
    }

    private suspend fun classify(fens: List<String>) = recognizer.recognize(fens).getOrThrow()

    @Test
    fun classificationIsCheapEnoughToRunOnEveryMove() = runBlocking {
        catalog.allOpenings().getOrThrow() // warm the extracted database

        val cold = timeMicros { classify(NAJDORF) }
        val warm = (1..50).map { timeMicros { classify(NAJDORF) } }.average()
        println(
            "opening recognition: cold %.2f ms, warm %.3f ms for a 10-ply game"
                .format(cold / 1000, warm / 1000),
        )

        var incrementalTotal = 0.0
        for (ply in 1..NAJDORF.lastIndex) {
            incrementalTotal += timeMicros { classify(NAJDORF.take(ply + 1)) }
        }
        val perMove = incrementalTotal / NAJDORF.lastIndex
        println("opening recognition: %.3f ms per move while playing".format(perMove / 1000))

        val lineLookup = (1..NAJDORF_UCI.size).map { ply ->
            timeMicros { catalog.findByUciPrefix(NAJDORF_UCI.take(ply)).getOrThrow() }
        }.average()
        println("findByUciPrefix (the old analysis lookup): %.3f ms per move".format(lineLookup / 1000))

        assertEquals("B90", classify(NAJDORF)!!.eco)
        assertTrue("warm classification must stay under a frame", warm < 25_000)
        assertTrue("one new position per move must stay under a frame", perMove < 25_000)
    }

    private companion object {
        val NAJDORF_UCI = listOf(
            "e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6",
        )

        val NAJDORF = listOf(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -",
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
    }
}
