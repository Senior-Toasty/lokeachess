package com.lokeachess.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class PuzzleFormatTest {

    @Test
    fun mateThemesReadNaturally() {
        assertEquals("Mate in 2", formatPuzzleTheme("mateIn2"))
        assertEquals("Mate in 3", formatPuzzleTheme("mateIn3"))
    }

    @Test
    fun camelCaseThemesAreSpacedAndCapitalised() {
        assertEquals("Rook endgame", formatPuzzleTheme("rookEndgame"))
        assertEquals("Very long", formatPuzzleTheme("veryLong"))
        assertEquals("Fork", formatPuzzleTheme("fork"))
    }
}
