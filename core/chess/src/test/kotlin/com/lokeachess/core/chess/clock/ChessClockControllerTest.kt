package com.lokeachess.core.chess.clock

import com.lokeachess.core.rust.ChessSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessClockControllerTest {

    private class FakeMonotonicTimeSource(var nowMs: Long = 10_000L) : MonotonicTimeSource {
        override fun elapsedRealtimeMs(): Long = nowMs
    }

    @Test
    fun monotonicElapsedTimeDeductsOnlyFromActiveSideAndAppliesIncrement() {
        val timeSource = FakeMonotonicTimeSource(1_000L)
        val clock = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig(baseTimeMs = 180_000L, incrementMs = 2_000L),
        )

        val started = clock.startOrResume(ChessSide.WHITE)
        assertTrue(started.isRunning)
        assertEquals(ChessSide.WHITE, started.activeSide)

        // Advance 4.5s on White's turn; Black must stay untouched at 180_000ms.
        timeSource.nowMs += 4_500L
        val midWhite = clock.currentSnapshot()
        assertEquals(175_500L, midWhite.whiteRemainingMs)
        assertEquals(180_000L, midWhite.blackRemainingMs)

        // White makes a valid move -> +2s increment (177_500ms) and switches to Black.
        val switched = clock.switchTurnAfterValidMove(ChessSide.WHITE)
        assertEquals(177_500L, switched.whiteRemainingMs)
        assertEquals(180_000L, switched.blackRemainingMs)
        assertEquals(ChessSide.BLACK, switched.activeSide)
        assertTrue(switched.isRunning)

        // Advance 3s on Black's turn; White must stay at 177_500ms.
        timeSource.nowMs += 3_000L
        val midBlack = clock.currentSnapshot()
        assertEquals(177_500L, midBlack.whiteRemainingMs)
        assertEquals(177_000L, midBlack.blackRemainingMs)
    }

    @Test
    fun premoveCostIsFlatAndChargedToThePremovingSide() {
        val timeSource = FakeMonotonicTimeSource(1_000L)
        val clock = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig(baseTimeMs = 180_000L, incrementMs = 0L),
        )
        clock.startOrResume(ChessSide.WHITE)

        val charged = clock.chargePremoveCost(ChessSide.WHITE)

        assertEquals(180_000L - ChessClockController.PREMOVE_COST_MS, charged.whiteRemainingMs)
        assertEquals(180_000L, charged.blackRemainingMs)
    }

    @Test
    fun premoveCostNeverFlagsThePremovingSide() {
        val timeSource = FakeMonotonicTimeSource(1_000L)
        val clock = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig(baseTimeMs = 50L, incrementMs = 0L),
        )
        clock.startOrResume(ChessSide.WHITE)

        val charged = clock.chargePremoveCost(ChessSide.WHITE)

        assertEquals(1L, charged.whiteRemainingMs)
        assertNull(charged.timedOutSide)
    }

    @Test
    fun premoveCostIsIgnoredWhenTheClockIsUntimed() {
        val timeSource = FakeMonotonicTimeSource(1_000L)
        val clock = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig.UNTIMED,
        )

        val charged = clock.chargePremoveCost(ChessSide.WHITE)

        assertEquals(0L, charged.whiteRemainingMs)
        assertFalse(charged.isRunning)
    }

    @Test
    fun pauseResumeAndBackgroundLifecyclePreserveExactRemainingTime() {
        val timeSource = FakeMonotonicTimeSource(5_000L)
        val clock = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig.BLITZ_5_0,
        )

        clock.startOrResume(ChessSide.WHITE)
        timeSource.nowMs += 2_000L

        val paused = clock.pause()
        assertFalse(paused.isRunning)
        assertEquals(298_000L, paused.whiteRemainingMs)

        // Time passes while paused -> clock must not tick.
        timeSource.nowMs += 30_000L
        assertEquals(298_000L, clock.currentSnapshot().whiteRemainingMs)

        // Resume, then simulate backgrounding and foregrounding.
        clock.startOrResume()
        timeSource.nowMs += 1_000L
        val backgrounded = clock.onAppBackgrounded()
        assertFalse(backgrounded.isRunning)
        assertEquals(297_000L, backgrounded.whiteRemainingMs)

        timeSource.nowMs += 60_000L
        val foregrounded = clock.onAppForegrounded()
        assertTrue(foregrounded.isRunning)
        assertEquals(297_000L, foregrounded.whiteRemainingMs)

        timeSource.nowMs += 2_000L
        assertEquals(295_000L, clock.currentSnapshot().whiteRemainingMs)
    }

    @Test
    fun timeoutPreventsIncrementAndFlagsTimedOutSide() {
        val timeSource = FakeMonotonicTimeSource(0L)
        val clock = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig(baseTimeMs = 5_000L, incrementMs = 3_000L),
        )

        clock.startOrResume(ChessSide.WHITE)
        timeSource.nowMs = 6_000L

        // Moving after flag fall must detect timeout without granting increment.
        val after = clock.switchTurnAfterValidMove(ChessSide.WHITE)
        assertEquals(0L, after.whiteRemainingMs)
        assertEquals(5_000L, after.blackRemainingMs)
        assertEquals(ChessSide.WHITE, after.timedOutSide)
        assertFalse(after.isRunning)
    }

    @Test
    fun untimedConfigNeverTicksOrTimesOut() {
        val timeSource = FakeMonotonicTimeSource(0L)
        val clock = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig.UNTIMED,
        )

        val snap = clock.startOrResume(ChessSide.WHITE)
        assertTrue(snap.isUntimed)
        assertFalse(snap.isRunning)
        assertNull(snap.activeSide)
        assertNull(snap.timedOutSide)

        timeSource.nowMs = 999_999L
        assertNull(clock.currentSnapshot().timedOutSide)
    }

    @Test
    fun restoreWithBothClocksExpiredPrioritizesTurnSide() {
        val clock = ChessClockController(
            timeSource = FakeMonotonicTimeSource(0L),
            initialConfig = ChessClockConfig.BLITZ_5_0,
        )

        val snap = clock.restore(
            newConfig = ChessClockConfig.BLITZ_5_0,
            whiteMs = 0L,
            blackMs = 0L,
            turnSide = ChessSide.BLACK,
            shouldRun = true,
        )
        assertEquals(ChessSide.BLACK, snap.timedOutSide)
        assertFalse(snap.isRunning)
    }
}
