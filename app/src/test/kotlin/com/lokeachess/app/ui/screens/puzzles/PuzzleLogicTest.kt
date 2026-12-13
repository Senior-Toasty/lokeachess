package com.lokeachess.app.ui.screens.puzzles

import com.lokeachess.core.rust.ChessPieceRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleLogicTest {

    @Test
    fun buildsUciMovesWithPromotionSuffix() {
        assertEquals("e2e4", buildUciMove("e2", "e4", null))
        assertEquals("e7e8q", buildUciMove("e7", "e8", ChessPieceRole.QUEEN))
        assertEquals("e7e8n", buildUciMove("e7", "e8", ChessPieceRole.KNIGHT))
        assertEquals("e7e8", buildUciMove("e7", "e8", ChessPieceRole.KING))
    }

    @Test
    fun matchesPromotionOnlyWhenSolutionSpecifiesIt() {
        assertTrue(isSolutionMove("e7e8q", "e7", "e8", ChessPieceRole.QUEEN))
        assertFalse(isSolutionMove("e7e8q", "e7", "e8", ChessPieceRole.ROOK))
        assertTrue(isSolutionMove("e7e8", "e7", "e8", null))
        assertTrue(isSolutionMove("e7e8", "e7", "e8", ChessPieceRole.QUEEN))
    }

    @Test
    fun rejectsUnrelatedMoves() {
        assertFalse(isSolutionMove("e2e4", "d2", "d4", null))
        assertFalse(isSolutionMove("", "e2", "e4", null))
    }

    @Test
    fun parsesSolutionPromotion() {
        assertEquals(ChessPieceRole.QUEEN, solutionPromotion("a7a8q"))
        assertEquals(ChessPieceRole.ROOK, solutionPromotion("a7a8r"))
        assertEquals(ChessPieceRole.BISHOP, solutionPromotion("a7a8b"))
        assertEquals(ChessPieceRole.KNIGHT, solutionPromotion("a7a8n"))
        assertNull(solutionPromotion("a7a8"))
    }

    @Test
    fun advancesWithinSolutionBounds() {
        assertEquals(1, nextSolutionIndex(0, 3))
        assertEquals(3, nextSolutionIndex(2, 3))
        assertEquals(3, nextSolutionIndex(3, 3))
    }
}
