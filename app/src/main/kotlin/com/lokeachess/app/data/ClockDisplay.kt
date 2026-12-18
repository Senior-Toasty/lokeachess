package com.lokeachess.app.data

import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.rust.ChessSide

/**
 * Everything the clock widgets actually draw from a [ClockSnapshot].
 *
 * The engine ticks at 100 ms so flag fall stays precise, but the widgets only show whole
 * seconds, low-time colouring and the running/active side. Comparing this key lets the
 * view models skip the state copies (and the recompositions they trigger) that would not
 * change a single pixel.
 */
data class ClockDisplayKey(
    val whiteText: String,
    val blackText: String,
    val whiteLow: Boolean,
    val blackLow: Boolean,
    val activeSide: ChessSide?,
    val isRunning: Boolean,
    val timedOutSide: ChessSide?,
    val isUntimed: Boolean,
) {
    companion object {
        /** Below this remaining time the clock turns red. Matches `isLowTime` in the game screen. */
        const val LOW_TIME_MS = 30_000L

        fun of(snapshot: ClockSnapshot): ClockDisplayKey = ClockDisplayKey(
            whiteText = formatClock(snapshot.whiteRemainingMs),
            blackText = formatClock(snapshot.blackRemainingMs),
            whiteLow = isLowTime(snapshot.whiteRemainingMs),
            blackLow = isLowTime(snapshot.blackRemainingMs),
            activeSide = snapshot.activeSide,
            isRunning = snapshot.isRunning,
            timedOutSide = snapshot.timedOutSide,
            isUntimed = snapshot.isUntimed,
        )

        fun isLowTime(remainingMs: Long): Boolean = remainingMs in 1..LOW_TIME_MS
    }
}
