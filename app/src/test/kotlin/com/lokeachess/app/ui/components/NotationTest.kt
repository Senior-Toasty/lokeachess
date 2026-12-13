package com.lokeachess.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotationTest {

    @Test
    fun formatsWhiteFirstLine() {
        assertEquals(
            "1. e4 e5 2. Nf3 Nc6",
            formatSanLine(listOf("e4", "e5", "Nf3", "Nc6"), startingFullMove = 1, whiteToMove = true),
        )
    }

    @Test
    fun formatsBlackFirstLine() {
        assertEquals(
            "1... c5 2. Nf3",
            formatSanLine(listOf("c5", "Nf3"), startingFullMove = 1, whiteToMove = false),
        )
    }

    @Test
    fun formatsFromMidGameMoveNumber() {
        assertEquals(
            "12. Bb5 a6 13. Ba4",
            formatSanLine(listOf("Bb5", "a6", "Ba4"), startingFullMove = 12, whiteToMove = true),
        )
    }

    @Test
    fun emptyLineIsBlank() {
        assertTrue(formatSanLine(emptyList(), 1, true).isEmpty())
    }

    @Test
    fun uciSquaresExtractsOriginAndDestination() {
        assertEquals(setOf("e2", "e4"), uciSquares("e2e4"))
        assertEquals(setOf("e7", "e8"), uciSquares("e7e8q"))
        assertTrue(uciSquares("bad").isEmpty())
    }
}
