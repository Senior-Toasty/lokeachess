package com.lokeachess.app.ui.screens.puzzles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleThemeGroupingTest {

    @Test
    fun themesAreGroupedIntoReferenceCategories() {
        val groups = groupPuzzleThemes(
            listOf(
                "opening",
                "middlegame",
                "rookEndgame",
                "mateIn2",
                "smotheredMate",
                "fork",
                "castling",
                "veryLong",
                "superGM",
                "unmappedTheme",
            ),
        )
        val byTitle = groups.associate { it.title to it.themes }
        assertEquals(listOf("opening"), byTitle["Opening"])
        assertEquals(listOf("middlegame"), byTitle["Middlegame"])
        assertEquals(listOf("rookEndgame"), byTitle["Endgames"])
        assertEquals(listOf("mateIn2", "smotheredMate"), byTitle["Checkmate patterns"])
        assertEquals(listOf("fork"), byTitle["Tactics"])
        assertEquals(listOf("castling"), byTitle["Special moves"])
        assertEquals(listOf("veryLong"), byTitle["Puzzle length"])
        assertEquals(listOf("superGM"), byTitle["Difficulty"])
        assertEquals(listOf("unmappedTheme"), byTitle["Other"])
    }

    @Test
    fun everyThemeAppearsExactlyOnce() {
        val themes = listOf("opening", "fork", "mateIn1", "queenEndgame", "promotion", "short", "master")
        val grouped = groupPuzzleThemes(themes).flatMap { it.themes }
        assertEquals(themes.size, grouped.size)
        assertTrue(grouped.containsAll(themes))
    }
}
