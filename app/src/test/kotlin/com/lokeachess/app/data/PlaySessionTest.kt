package com.lokeachess.app.data

import com.lokeachess.core.stockfish.DifficultyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaySessionTest {

    @Test
    fun legacyBotPreferencesMapToNearestEngineLevel() {
        assertEquals(DifficultyLevel.LEVEL_2, legacyDifficultyLevel("pip"))
        assertEquals(DifficultyLevel.LEVEL_4, legacyDifficultyLevel("clara"))
        assertEquals(DifficultyLevel.LEVEL_5, legacyDifficultyLevel("milo"))
        assertEquals(DifficultyLevel.LEVEL_7, legacyDifficultyLevel("nora"))
        assertEquals(DifficultyLevel.LEVEL_9, legacyDifficultyLevel("theo"))
        assertEquals(DifficultyLevel.LEVEL_10, legacyDifficultyLevel("iris"))
        assertEquals(DifficultyLevel.LEVEL_11, legacyDifficultyLevel("atlas"))
        assertEquals(DifficultyLevel.LEVEL_12, legacyDifficultyLevel("vega"))
        assertNull(legacyDifficultyLevel("unknown"))
        assertNull(legacyDifficultyLevel(null))
    }

    @Test
    fun opponentNameComesFromDifficultyAndDefaultsToLevelFour() {
        assertEquals("Stockfish level 4", PlaySession().opponentName)
        assertEquals(
            "Stockfish level 12",
            PlaySession(difficulty = DifficultyLevel.LEVEL_12).opponentName,
        )
    }

    @Test
    fun computerSetupCarriesPracticeAndCasualFlags() {
        val session = PlaySession(
            mode = PlayMode.VS_COMPUTER,
            difficulty = DifficultyLevel.LEVEL_7,
            practiceMode = true,
            casual = true,
        )
        assertEquals(PlayMode.VS_COMPUTER, session.mode)
        assertEquals(true, session.practiceMode)
        assertEquals(true, session.casual)
    }
}
