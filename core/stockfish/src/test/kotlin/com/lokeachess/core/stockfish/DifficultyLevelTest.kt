package com.lokeachess.core.stockfish

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DifficultyLevelTest {

    private data class Expected(
        val level: Int,
        val skill: Int,
        val multiPv: Int,
        val moveTimeMs: Long,
        val threads: Int,
    )

    private val expected = listOf(
        Expected(1, -12, 10, 500L, 1),
        Expected(2, -6, 8, 500L, 1),
        Expected(3, 0, 6, 610L, 1),
        Expected(4, 4, 5, 765L, 1),
        Expected(5, 7, 5, 920L, 1),
        Expected(6, 9, 4, 1_075L, 2),
        Expected(7, 11, 4, 1_225L, 2),
        Expected(8, 13, 4, 1_380L, 2),
        Expected(9, 15, 4, 1_535L, 2),
        Expected(10, 17, 4, 1_690L, 2),
        Expected(11, 19, 4, 1_845L, 2),
        Expected(12, 20, 4, 2_000L, 2),
    )

    @Test
    fun exposesTheSpecifiedTwelveLevels() {
        assertEquals(12, DifficultyLevel.entries.size)
        DifficultyLevel.entries.zip(expected).forEach { (actual, spec) ->
            assertEquals(spec.level, actual.level)
            assertEquals(spec.skill, actual.skillLevel)
            assertEquals(spec.multiPv, actual.multiPv)
            assertEquals(spec.moveTimeMs, actual.moveTimeMs)
            assertEquals(spec.threads, actual.threads)
        }
    }

    @Test
    fun allDifficultyLevelsProduceValidSearchLimits() {
        DifficultyLevel.entries.forEach { level ->
            val limits = level.engineConfig(maxThreads = 2).toSearchLimits()
            assertEquals(level.multiPv, limits.multiPv)
        }
    }

    @Test
    fun lowLevelsRequireFairyStockfishAndDefaultIsLevelFour() {
        assertTrue(DifficultyLevel.LEVEL_1.engineConfig(maxThreads = 2).requiresFairyStockfish)
        assertTrue(DifficultyLevel.LEVEL_2.engineConfig(maxThreads = 2).requiresFairyStockfish)
        assertTrue(!DifficultyLevel.LEVEL_3.engineConfig(maxThreads = 2).requiresFairyStockfish)
        assertEquals(DifficultyLevel.LEVEL_4, DifficultyLevel.DEFAULT)
        assertEquals("Stockfish level 4", DifficultyLevel.DEFAULT.displayName)
    }

    @Test
    fun capsThreadsToDeviceCapacityAndFallsBackToDefaultLevel() {
        val config = DifficultyLevel.LEVEL_12.engineConfig(maxThreads = 1)
        assertEquals(1, config.threads)
        assertEquals(DifficultyLevel.LEVEL_4, DifficultyLevel.fromLevel(999))
        assertEquals(DifficultyLevel.LEVEL_7, DifficultyLevel.fromName("LEVEL_7"))
    }

    @Test
    fun selectsTheFairyBinaryOnlyForConfigurationsThatNeedIt() {
        assertEquals(
            AndroidStockfishBinaryLocator.FAIRY_STOCKFISH_LIBRARY_FILENAME,
            AndroidStockfishBinaryLocator.libraryFilename(DifficultyLevel.LEVEL_1.engineConfig(1)),
        )
        assertEquals(
            AndroidStockfishBinaryLocator.STOCKFISH_LIBRARY_FILENAME,
            AndroidStockfishBinaryLocator.libraryFilename(DifficultyLevel.LEVEL_4.engineConfig(1)),
        )
        assertEquals(
            AndroidStockfishBinaryLocator.FAIRY_STOCKFISH_LIBRARY_FILENAME,
            AndroidStockfishBinaryLocator.libraryFilename(
                DifficultyLevel.LEVEL_4.engineConfig(1).copy(uciVariant = "atomic"),
            ),
        )
    }
}
