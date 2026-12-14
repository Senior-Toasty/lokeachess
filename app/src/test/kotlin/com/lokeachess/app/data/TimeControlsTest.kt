package com.lokeachess.app.data

import com.lokeachess.core.chess.clock.ChessClockConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeControlsTest {

    @Test
    fun formatsClocksWithCeilingSeconds() {
        assertEquals("00:00", formatClock(0))
        assertEquals("00:01", formatClock(1))
        assertEquals("00:01", formatClock(999))
        assertEquals("00:01", formatClock(1_000))
        assertEquals("00:59", formatClock(59_000))
        assertEquals("01:00", formatClock(60_000))
        assertEquals("1:00:00", formatClock(3_600_000))
        assertEquals("1:01:01", formatClock(3_661_000))
    }

    @Test
    fun presetsIncludeExpectedTimeControls() {
        val ids = TimeControls.presets.map { it.id }
        assertTrue(ids.contains("bullet_1_0"))
        assertTrue(ids.contains("blitz_3_2"))
        assertTrue(ids.contains("rapid_10_0"))
        assertTrue(ids.contains("classical_30_20"))
        assertTrue(ids.contains("untimed"))
        assertEquals(14, TimeControls.presets.size)
    }

    @Test
    fun quickMatchUsesRealPresets() {
        assertEquals(3, TimeControls.quickMatch.size)
        TimeControls.quickMatch.forEach { preset ->
            assertTrue(TimeControls.presets.contains(preset))
        }
    }

    @Test
    fun untimedPresetIsFlagged() {
        val untimed = TimeControls.byId("untimed")
        assertTrue(untimed.config.isUntimed)
        assertEquals("Unlimited", untimed.displayName)
    }

    @Test
    fun customControlsUseQuarterMinuteStepsAndRejectZeroZero() {
        assertEquals(15_000L, TimeControls.sanitizeCustom(10_000L, 2_000L).baseTimeMs)
        assertEquals(75_000L, TimeControls.sanitizeCustom(70_000L, 0L).baseTimeMs)
        assertTrue(TimeControls.sanitizeCustom(0L, 5_000L).isUntimed)
        assertEquals("0.25+0", TimeControls.displayName(ChessClockConfig(15_000L, 0L)))
        assertEquals("1.5+2", TimeControls.displayName(ChessClockConfig(90_000L, 2_000L)))
    }

    @Test
    fun byIdFallsBackToRapid() {
        assertEquals("rapid_10_0", TimeControls.byId("missing").id)
    }

    @Test
    fun findMatchesByConfiguration() {
        val preset = TimeControls.byId("blitz_3_2")
        assertEquals(preset, TimeControls.find(ChessClockConfig.BLITZ_3_2))
    }
}
