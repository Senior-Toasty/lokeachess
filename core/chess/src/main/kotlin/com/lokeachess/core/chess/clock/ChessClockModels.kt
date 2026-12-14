package com.lokeachess.core.chess.clock

import com.lokeachess.core.rust.ChessSide

data class ChessClockConfig(
    val baseTimeMs: Long,
    val incrementMs: Long = 0L,
) {
    init {
        require(baseTimeMs >= 0L) { "baseTimeMs must be non-negative" }
        require(incrementMs >= 0L) { "incrementMs must be non-negative" }
    }

    val isUntimed: Boolean get() = baseTimeMs == 0L

    companion object {
        val UNTIMED = ChessClockConfig(baseTimeMs = 0L, incrementMs = 0L)
        val BULLET_1_0 = ChessClockConfig(baseTimeMs = 60_000L, incrementMs = 0L)
        val BLITZ_3_2 = ChessClockConfig(baseTimeMs = 180_000L, incrementMs = 2_000L)
        val BLITZ_5_0 = ChessClockConfig(baseTimeMs = 300_000L, incrementMs = 0L)
        val BLITZ_5_3 = ChessClockConfig(baseTimeMs = 300_000L, incrementMs = 3_000L)
        val RAPID_10_0 = ChessClockConfig(baseTimeMs = 600_000L, incrementMs = 0L)
        val RAPID_15_10 = ChessClockConfig(baseTimeMs = 900_000L, incrementMs = 10_000L)
        val DEFAULT = BLITZ_5_3
    }
}

data class ClockSnapshot(
    val config: ChessClockConfig,
    val whiteRemainingMs: Long,
    val blackRemainingMs: Long,
    val activeSide: ChessSide?,
    val isRunning: Boolean,
    val timedOutSide: ChessSide?,
) {
    val isUntimed: Boolean get() = config.isUntimed
}
