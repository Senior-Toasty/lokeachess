package com.lokeachess.core.stockfish

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DifficultyLevelTest {

    @Test
    fun exposesTwelveOrderedLevelsWithDistinctStrengthSettings() {
        assertEquals(12, DifficultyLevel.entries.size)
        assertEquals((1..12).toList(), DifficultyLevel.entries.map { it.level })
        assertEquals(DifficultyLevel.entries.size, DifficultyLevel.entries.map { it.skillLevel }.toSet().size)
        assertTrue(DifficultyLevel.entries.zipWithNext().all { (a, b) -> a.skillLevel < b.skillLevel })
        assertTrue(DifficultyLevel.entries.zipWithNext().all { (a, b) -> a.moveTimeMs <= b.moveTimeMs })
    }

    @Test
    fun lowLevelsUseLowSkillAndHighMultiPv() {
        val easiest = DifficultyLevel.LEVEL_1.engineConfig(maxThreads = 1)
        assertEquals(0, easiest.skillLevel)
        assertEquals(10, easiest.multiPv)
        assertTrue(!easiest.requiresFairyStockfish)

        val hardest = DifficultyLevel.LEVEL_12.engineConfig(maxThreads = 1)
        assertEquals(20, hardest.skillLevel)
        assertEquals(1, hardest.multiPv)
        assertTrue(!hardest.requiresFairyStockfish)
    }

    @Test
    fun capsThreadsToDeviceCapacityAndFallsBackToDefaultLevel() {
        val config = DifficultyLevel.LEVEL_12.engineConfig(maxThreads = 2)
        assertEquals(2, config.threads)
        assertEquals(DifficultyLevel.LEVEL_4, DifficultyLevel.fromLevel(999))
        assertEquals(DifficultyLevel.LEVEL_7, DifficultyLevel.fromName("LEVEL_7"))
    }
}
