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
        assertTrue(ids.contains("untimed"))
        assertEquals(6, TimeControls.presets.size)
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
        assertEquals("Untimed", untimed.displayName)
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
