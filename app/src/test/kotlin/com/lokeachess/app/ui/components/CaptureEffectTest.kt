package com.lokeachess.app.ui.components

import com.lokeachess.core.rust.ChessVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureEffectTest {

    @Test
    fun quietMovesHaveNoEffect() {
        assertTrue(BoardGeometry.captureEffectSquares(ChessVariant.STANDARD, "e2e4", false).isEmpty())
        assertTrue(BoardGeometry.captureEffectSquares(ChessVariant.ATOMIC, "e2e4", false).isEmpty())
    }

    @Test
    fun standardCapturePulsesOnlyTheDestination() {
        assertEquals(
            setOf("d5"),
            BoardGeometry.captureEffectSquares(ChessVariant.STANDARD, "e4d5", true),
        )
    }

    @Test
    fun atomicCaptureExplodesDestinationAndNeighbours() {
        val squares = BoardGeometry.captureEffectSquares(ChessVariant.ATOMIC, "e4d5", true)
        assertEquals(9, squares.size)
        assertTrue(squares.containsAll(listOf("c4", "d4", "e4", "c5", "d5", "e5", "c6", "d6", "e6")))
    }

    @Test
    fun malformedMoveHasNoEffect() {
        assertTrue(BoardGeometry.captureEffectSquares(ChessVariant.STANDARD, null, true).isEmpty())
        assertTrue(BoardGeometry.captureEffectSquares(ChessVariant.ATOMIC, "e4", true).isEmpty())
    }
}
