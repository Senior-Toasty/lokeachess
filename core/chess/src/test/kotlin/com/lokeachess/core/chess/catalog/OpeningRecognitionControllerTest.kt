package com.lokeachess.core.chess.catalog

import com.lokeachess.core.rust.ChessVariant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The stale-answer guard. A screen updates the FEN list on every move, so an answer for ply 4
 * must never overwrite the name of ply 5; the fake recognizer below is the only way to make the
 * older answer arrive last on purpose.
 */
class OpeningRecognitionControllerTest {

    /** Answers "slow" only when [gate] opens, so the caller can publish "fast" in between. */
    private class GatedRecognizer(private val gate: CompletableDeferred<Unit>) : OpeningRecognizer {
        val asked = mutableListOf<List<String>>()

        override suspend fun recognize(
            fens: List<String>,
            variant: ChessVariant,
        ): Result<RecognizedOpening?> {
            asked += fens
            if (fens.first() == "slow") gate.await()
            return Result.success(
                RecognizedOpening(
                    eco = "B00",
                    name = fens.first(),
                    pgn = "1. e4",
                    plies = fens.size,
                    matchedPly = fens.size - 1,
                    inBook = true,
                ),
            )
        }
    }

    @Test
    fun aSupersededRequestDoesNotPublishItsAnswer() = runTest {
        val gate = CompletableDeferred<Unit>()
        val published = mutableListOf<String?>()
        val controller = OpeningRecognitionController(GatedRecognizer(gate), this) { result ->
            published += result?.name
        }

        controller.update(listOf("slow"))
        controller.update(listOf("fast"))
        advanceUntilIdle()
        assertEquals(listOf<String?>("fast"), published)

        // The first request was cancelled at its suspension point, so opening the gate cannot
        // bring it back to life.
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf<String?>("fast"), published)
    }

    @Test
    fun clearCancelsThePendingRequestAndPublishesNothing() = runTest {
        val gate = CompletableDeferred<Unit>()
        val published = mutableListOf<String?>()
        val controller = OpeningRecognitionController(GatedRecognizer(gate), this) { result ->
            published += result?.name
        }

        controller.update(listOf("slow"))
        controller.clear()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf<String?>(null), published)
    }

    @Test
    fun theNewestRequestWinsWhenAnswersArriveInOrder() = runTest {
        val gate = CompletableDeferred<Unit>().also { it.complete(Unit) }
        val recognizer = GatedRecognizer(gate)
        val published = mutableListOf<String?>()
        val controller = OpeningRecognitionController(recognizer, this) { result ->
            published += result?.name
        }

        controller.update(listOf("a"))
        advanceUntilIdle()
        controller.update(listOf("b", "c"))
        advanceUntilIdle()

        assertEquals(listOf<String?>("a", "b"), published)
        assertEquals(2, recognizer.asked.size)
        assertEquals(listOf("b", "c"), recognizer.asked.last())
    }
}
