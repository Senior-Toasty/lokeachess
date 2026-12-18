package com.lokeachess.app.data

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ChessClockController
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.clock.MonotonicTimeSource
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockDisplayKeyTest {
    private class FakeTimeSource(var nowMs: Long = 0L) : MonotonicTimeSource {
        override fun elapsedRealtimeMs(): Long = nowMs
    }

    private fun snapshot(
        whiteMs: Long = 60_000L,
        blackMs: Long = 60_000L,
        activeSide: ChessSide? = ChessSide.WHITE,
        isRunning: Boolean = true,
        timedOutSide: ChessSide? = null,
        config: ChessClockConfig = ChessClockConfig(baseTimeMs = 60_000L),
    ) = ClockSnapshot(
        config = config,
        whiteRemainingMs = whiteMs,
        blackRemainingMs = blackMs,
        activeSide = activeSide,
        isRunning = isRunning,
        timedOutSide = timedOutSide,
    )

    @Test
    fun subSecondTicksShareOneKey() {
        assertEquals(ClockDisplayKey.of(snapshot(whiteMs = 60_000L)), ClockDisplayKey.of(snapshot(whiteMs = 59_001L)))
        assertNotEquals(ClockDisplayKey.of(snapshot(whiteMs = 60_000L)), ClockDisplayKey.of(snapshot(whiteMs = 59_000L)))
    }

    @Test
    fun lowTimeAndRunningChangesAreVisible() {
        assertNotEquals(ClockDisplayKey.of(snapshot(whiteMs = 30_001L)), ClockDisplayKey.of(snapshot(whiteMs = 30_000L)))
        assertTrue(ClockDisplayKey.of(snapshot(whiteMs = 30_000L)).whiteLow)
        assertNotEquals(ClockDisplayKey.of(snapshot(isRunning = true)), ClockDisplayKey.of(snapshot(isRunning = false)))
        assertNotEquals(ClockDisplayKey.of(snapshot(activeSide = ChessSide.WHITE)), ClockDisplayKey.of(snapshot(activeSide = ChessSide.BLACK)))
        assertNotEquals(
            ClockDisplayKey.of(snapshot(timedOutSide = null)),
            ClockDisplayKey.of(snapshot(timedOutSide = ChessSide.WHITE)),
        )
    }

    @Test
    fun untimedClockHasNoLowTime() {
        val untimed = snapshot(
            whiteMs = 0L,
            blackMs = 0L,
            activeSide = null,
            isRunning = false,
            config = ChessClockConfig(baseTimeMs = 0L),
        )
        val key = ClockDisplayKey.of(untimed)
        assertTrue(key.isUntimed)
        assertTrue(!key.whiteLow && !key.blackLow)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun runningClockUpdatesTheScreenOncePerSecond() = runTest {
        val timeSource = FakeTimeSource(0L)
        val controller = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig(baseTimeMs = 300_000L),
        )
        controller.startOrResume()
        val keys = mutableListOf<ClockDisplayKey>()
        val collector = launch {
            controller.clockFlow.collect { snapshot ->
                val key = ClockDisplayKey.of(snapshot)
                if (keys.lastOrNull() != key) keys += key
            }
        }
        val ticker = launch { controller.startTicker(this) }
        repeat(30) {
            advanceTimeBy(100L)
            timeSource.nowMs += 100L
            controller.currentSnapshot()
        }
        ticker.cancel()
        collector.cancel()
        // 3 seconds of play: the engine emitted 30 snapshots, the screen only needed 3 updates.
        assertEquals(3, keys.size)
    }
}
