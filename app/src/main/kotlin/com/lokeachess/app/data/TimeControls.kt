package com.lokeachess.app.data

import com.lokeachess.core.chess.clock.ChessClockConfig

data class TimeControlPreset(
    val id: String,
    val label: String,
    val category: String,
    val config: ChessClockConfig,
) {
    val displayName: String
        get() = if (config.isUntimed) {
            "Untimed"
        } else {
            "$category $label"
        }
}

object TimeControls {
    val presets: List<TimeControlPreset> = listOf(
        TimeControlPreset(
            id = "bullet_1_0",
            label = "1+0",
            category = "Bullet",
            config = ChessClockConfig.BULLET_1_0,
        ),
        TimeControlPreset(
            id = "blitz_3_2",
            label = "3+2",
            category = "Blitz",
            config = ChessClockConfig.BLITZ_3_2,
        ),
        TimeControlPreset(
            id = "blitz_5_0",
            label = "5+0",
            category = "Blitz",
            config = ChessClockConfig.BLITZ_5_0,
        ),
        TimeControlPreset(
            id = "rapid_10_0",
            label = "10+0",
            category = "Rapid",
            config = ChessClockConfig.RAPID_10_0,
        ),
        TimeControlPreset(
            id = "rapid_15_10",
            label = "15+10",
            category = "Rapid",
            config = ChessClockConfig.RAPID_15_10,
        ),
        TimeControlPreset(
            id = "untimed",
            label = "∞",
            category = "Casual",
            config = ChessClockConfig.UNTIMED,
        ),
    )

    val quickMatch: List<TimeControlPreset> = listOf(
        presets.first { it.id == "blitz_3_2" },
        presets.first { it.id == "rapid_10_0" },
        presets.first { it.id == "rapid_15_10" },
    )

    fun byId(id: String): TimeControlPreset = presets.firstOrNull { it.id == id } ?: presets[3]

    fun find(config: ChessClockConfig): TimeControlPreset? =
        presets.firstOrNull { it.config == config }
}

/**
 * Formats a clock value as `mm:ss`, or `h:mm:ss` past one hour.
 */
fun formatClock(millis: Long): String {
    val safe = millis.coerceAtLeast(0L)
    val totalSeconds = (safe + 999L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
