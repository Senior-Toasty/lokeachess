package com.lokeachess.core.chess.clock

import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Thread-safe chess clock state machine driven by a [MonotonicTimeSource].
 *
 * Guarantees at most one side ticks at any instant and never runs multiple
 * simultaneous background ticker coroutines.
 */
class ChessClockController(
    private val timeSource: MonotonicTimeSource = AndroidMonotonicTimeSource(),
    initialConfig: ChessClockConfig = ChessClockConfig.BLITZ_5_0,
) {
    private val lock = Any()

    private var config: ChessClockConfig = initialConfig
    private var whiteRemainingMs: Long = initialConfig.baseTimeMs
    private var blackRemainingMs: Long = initialConfig.baseTimeMs
    private var activeSide: ChessSide? = if (initialConfig.isUntimed) null else ChessSide.WHITE
    private var isRunning: Boolean = false
    private var timedOutSide: ChessSide? = null
    private var lastAnchorMonotonicMs: Long = 0L
    private var pausedByLifecycle: Boolean = false
    private var tickerJob: Job? = null

    private val _clockFlow = MutableStateFlow(computeSnapshotLocked(timeSource.elapsedRealtimeMs()))
    val clockFlow: StateFlow<ClockSnapshot> = _clockFlow.asStateFlow()

    fun reset(newConfig: ChessClockConfig, startImmediately: Boolean = false): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            config = newConfig
            whiteRemainingMs = newConfig.baseTimeMs
            blackRemainingMs = newConfig.baseTimeMs
            activeSide = if (newConfig.isUntimed) null else ChessSide.WHITE
            timedOutSide = null
            pausedByLifecycle = false
            isRunning = startImmediately && !newConfig.isUntimed
            lastAnchorMonotonicMs = if (isRunning) now else 0L
            emitLocked(now)
        }
    }

    fun restore(
        newConfig: ChessClockConfig,
        whiteMs: Long,
        blackMs: Long,
        turnSide: ChessSide?,
        shouldRun: Boolean,
    ): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            config = newConfig
            whiteRemainingMs = whiteMs.coerceAtLeast(0L)
            blackRemainingMs = blackMs.coerceAtLeast(0L)
            activeSide = if (newConfig.isUntimed) null else turnSide
            pausedByLifecycle = false
            timedOutSide = when {
                newConfig.isUntimed -> null
                turnSide == ChessSide.BLACK && blackRemainingMs <= 0L -> ChessSide.BLACK
                whiteRemainingMs <= 0L -> ChessSide.WHITE
                blackRemainingMs <= 0L -> ChessSide.BLACK
                else -> null
            }
            isRunning = shouldRun && !newConfig.isUntimed && timedOutSide == null && activeSide != null
            lastAnchorMonotonicMs = if (isRunning) now else 0L
            emitLocked(now)
        }
    }

    fun currentSnapshot(): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            settleElapsedLocked(now)
            emitLocked(now)
        }
    }

    fun startOrResume(side: ChessSide? = null): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            settleElapsedLocked(now)
            if (config.isUntimed || timedOutSide != null) {
                isRunning = false
                return@synchronized emitLocked(now)
            }
            if (side != null) {
                activeSide = side
            } else if (activeSide == null) {
                activeSide = ChessSide.WHITE
            }
            pausedByLifecycle = false
            isRunning = true
            lastAnchorMonotonicMs = now
            emitLocked(now)
        }
    }

    fun pause(): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            settleElapsedLocked(now)
            isRunning = false
            pausedByLifecycle = false
            lastAnchorMonotonicMs = 0L
            emitLocked(now)
        }
    }

    fun stop(): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            settleElapsedLocked(now)
            isRunning = false
            pausedByLifecycle = false
            activeSide = null
            lastAnchorMonotonicMs = 0L
            emitLocked(now)
        }
    }

    fun onAppBackgrounded(): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            val wasRunning = isRunning
            settleElapsedLocked(now)
            isRunning = false
            pausedByLifecycle = wasRunning && timedOutSide == null
            lastAnchorMonotonicMs = 0L
            emitLocked(now)
        }
    }

    fun onAppForegrounded(): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            if (pausedByLifecycle && !config.isUntimed && timedOutSide == null && activeSide != null) {
                isRunning = true
                lastAnchorMonotonicMs = now
            }
            pausedByLifecycle = false
            emitLocked(now)
        }
    }

    /**
     * Settles elapsed time for [movedSide], checks for timeout before increment,
     * applies increment if still alive, and starts the opponent's clock.
     */
    fun switchTurnAfterValidMove(movedSide: ChessSide, keepRunning: Boolean = true): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            if (config.isUntimed) {
                isRunning = false
                activeSide = null
                return@synchronized emitLocked(now)
            }

            settleElapsedLocked(now)
            if (timedOutSide != null) {
                isRunning = false
                return@synchronized emitLocked(now)
            }

            when (movedSide) {
                ChessSide.WHITE -> whiteRemainingMs += config.incrementMs
                ChessSide.BLACK -> blackRemainingMs += config.incrementMs
            }

            activeSide = movedSide.opposite()
            pausedByLifecycle = false
            isRunning = keepRunning
            lastAnchorMonotonicMs = if (isRunning) now else 0L
            emitLocked(now)
        }
    }

    /**
     * Starts a single periodic observer coroutine (canceling any prior one) to publish
     * snapshots and notify [onTimeout] when time expires. UI does not drive timekeeping.
     */
    fun startTicker(
        scope: CoroutineScope,
        tickIntervalMs: Long = 100L,
        onTimeout: (ChessSide) -> Unit = {},
    ) {
        require(tickIntervalMs > 0L) { "tickIntervalMs must be positive" }
        synchronized(lock) {
            tickerJob?.cancel()
            tickerJob = scope.launch {
                var notifiedTimeout = false
                while (isActive) {
                    val snapshot = currentSnapshot()
                    val flagged = snapshot.timedOutSide
                    if (flagged != null && !notifiedTimeout) {
                        notifiedTimeout = true
                        onTimeout(flagged)
                    } else if (flagged == null) {
                        notifiedTimeout = false
                    }
                    delay(tickIntervalMs)
                }
            }
        }
    }

    fun stopTicker() {
        synchronized(lock) {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    /**
     * Charges the flat premove cost to [side]. A premove is played instantly by the engine, so
     * the side that premoved pays a small fixed amount instead of the time it would have taken to
     * think. The charge leaves a millisecond behind, so a premove alone never ends the game: a
     * side that is out of time loses when its clock actually runs out, which the ticker settles.
     */
    fun chargePremoveCost(side: ChessSide, costMs: Long = PREMOVE_COST_MS): ClockSnapshot {
        val now = timeSource.elapsedRealtimeMs()
        return synchronized(lock) {
            if (config.isUntimed) {
                return@synchronized emitLocked(now)
            }
            settleElapsedLocked(now)
            if (timedOutSide != null) {
                return@synchronized emitLocked(now)
            }
            when (side) {
                ChessSide.WHITE -> whiteRemainingMs = (whiteRemainingMs - costMs).coerceAtLeast(1L)
                ChessSide.BLACK -> blackRemainingMs = (blackRemainingMs - costMs).coerceAtLeast(1L)
            }
            emitLocked(now)
        }
    }

    private fun settleElapsedLocked(nowMonotonicMs: Long) {
        if (!isRunning || config.isUntimed || timedOutSide != null) {
            return
        }
        val side = activeSide ?: return
        val elapsed = (nowMonotonicMs - lastAnchorMonotonicMs).coerceAtLeast(0L)
        lastAnchorMonotonicMs = nowMonotonicMs

        when (side) {
            ChessSide.WHITE -> {
                whiteRemainingMs = (whiteRemainingMs - elapsed).coerceAtLeast(0L)
                if (whiteRemainingMs == 0L) {
                    timedOutSide = ChessSide.WHITE
                    isRunning = false
                }
            }
            ChessSide.BLACK -> {
                blackRemainingMs = (blackRemainingMs - elapsed).coerceAtLeast(0L)
                if (blackRemainingMs == 0L) {
                    timedOutSide = ChessSide.BLACK
                    isRunning = false
                }
            }
        }
    }

    private fun computeSnapshotLocked(nowMonotonicMs: Long): ClockSnapshot {
        var white = whiteRemainingMs
        var black = blackRemainingMs
        var timeout = timedOutSide
        var running = isRunning

        if (running && !config.isUntimed && timeout == null && activeSide != null) {
            val elapsed = (nowMonotonicMs - lastAnchorMonotonicMs).coerceAtLeast(0L)
            when (activeSide) {
                ChessSide.WHITE -> {
                    white = (white - elapsed).coerceAtLeast(0L)
                    if (white == 0L) {
                        timeout = ChessSide.WHITE
                        running = false
                    }
                }
                ChessSide.BLACK -> {
                    black = (black - elapsed).coerceAtLeast(0L)
                    if (black == 0L) {
                        timeout = ChessSide.BLACK
                        running = false
                    }
                }
                null -> Unit
            }
        }

        return ClockSnapshot(
            config = config,
            whiteRemainingMs = white,
            blackRemainingMs = black,
            activeSide = activeSide,
            isRunning = running,
            timedOutSide = timeout,
        )
    }

    private fun emitLocked(nowMonotonicMs: Long): ClockSnapshot {
        val snap = computeSnapshotLocked(nowMonotonicMs)
        _clockFlow.value = snap
        return snap
    }

    companion object {
        /** Cost of one premove, as chess.com charges it. */
        const val PREMOVE_COST_MS = 100L
    }
}
