package com.lokeachess.app.data

import android.content.Context
import com.lokeachess.core.chess.clock.ChessClockConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TimeControlPreset(
    val id: String,
    val label: String,
    val category: String,
    val config: ChessClockConfig,
) {
    val displayName: String
        get() = if (config.isUntimed) {
            "Unlimited"
        } else {
            "$category $label"
        }
}

object TimeControls {
    private fun preset(id: String, label: String, category: String, baseSeconds: Long, incrementSeconds: Long) =
        TimeControlPreset(
            id = id,
            label = label,
            category = category,
            config = ChessClockConfig(baseSeconds * 1_000L, incrementSeconds * 1_000L),
        )

    val presets: List<TimeControlPreset> = listOf(
        preset("bullet_1_0", "1+0", "Bullet", 60, 0),
        preset("bullet_1_1", "1+1", "Bullet", 60, 1),
        preset("bullet_2_1", "2+1", "Bullet", 120, 1),
        preset("blitz_3_0", "3+0", "Blitz", 180, 0),
        preset("blitz_3_2", "3+2", "Blitz", 180, 2),
        preset("blitz_5_0", "5+0", "Blitz", 300, 0),
        preset("blitz_5_3", "5+3", "Blitz", 300, 3),
        preset("rapid_10_0", "10+0", "Rapid", 600, 0),
        preset("rapid_10_5", "10+5", "Rapid", 600, 5),
        preset("rapid_15_10", "15+10", "Rapid", 900, 10),
        preset("classical_30_0", "30+0", "Classical", 1_800, 0),
        preset("classical_30_20", "30+20", "Classical", 1_800, 20),
        preset("classical_60_0", "60+0", "Classical", 3_600, 0),
        TimeControlPreset(
            id = "untimed",
            label = "∞",
            category = "Casual",
            config = ChessClockConfig.UNTIMED,
        ),
    )

    val categories: List<String> = listOf("Bullet", "Blitz", "Rapid", "Classical", "Casual")

    val quickMatch: List<TimeControlPreset> = listOf(
        presets.first { it.id == "blitz_3_2" },
        presets.first { it.id == "rapid_10_0" },
        presets.first { it.id == "rapid_15_10" },
    )

    fun byId(id: String): TimeControlPreset = presets.firstOrNull { it.id == id } ?: presets[7]

    fun find(config: ChessClockConfig): TimeControlPreset? =
        presets.firstOrNull { it.config == config }

    fun displayName(config: ChessClockConfig): String {
        if (config.isUntimed) return "Unlimited"
        return "${formatMinutes(config.baseTimeMs)}+${config.incrementMs / 1_000L}"
    }

    fun isValidCustom(baseTimeMs: Long, incrementMs: Long): Boolean =
        (baseTimeMs == 0L && incrementMs == 0L) ||
            (baseTimeMs >= 15_000L && incrementMs >= 0L)

    /**
     * Clamps the picker's quarter-minute steps and turns any 0+increment
     * combination into unlimited time rather than an unplayable clock.
     */
    fun sanitizeCustom(baseTimeMs: Long, incrementMs: Long): ChessClockConfig {
        if (baseTimeMs <= 0L) return ChessClockConfig.UNTIMED
        val quarter = 15_000L
        val roundedBase = ((baseTimeMs + quarter / 2) / quarter) * quarter
        return ChessClockConfig(
            baseTimeMs = roundedBase.coerceIn(15_000L, 180 * 60_000L),
            incrementMs = incrementMs.coerceIn(0L, 180_000L),
        )
    }

    private fun formatMinutes(millis: Long): String {
        val minutes = millis / 60_000.0
        return if (minutes % 1.0 == 0.0) {
            minutes.toLong().toString()
        } else {
            "%.2f".format(minutes).trimEnd('0').trimEnd('.')
        }
    }
}

/**
 * One remembered time control shared by computer games, over-the-board games
 * and the standalone chess clock.
 */
class TimeControlPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(read())
    val config: StateFlow<ChessClockConfig> = _config.asStateFlow()

    fun setConfig(config: ChessClockConfig) {
        val sanitized = TimeControls.sanitizeCustom(config.baseTimeMs, config.incrementMs)
        prefs.edit()
            .putLong(KEY_BASE_TIME, sanitized.baseTimeMs)
            .putLong(KEY_INCREMENT, sanitized.incrementMs)
            .apply()
        _config.value = sanitized
    }

    fun reset() {
        prefs.edit().clear().apply()
        _config.value = ChessClockConfig.RAPID_10_0
    }

    private fun read(): ChessClockConfig {
        val base = prefs.getLong(KEY_BASE_TIME, ChessClockConfig.RAPID_10_0.baseTimeMs)
        val increment = prefs.getLong(KEY_INCREMENT, ChessClockConfig.RAPID_10_0.incrementMs)
        return TimeControls.sanitizeCustom(base, increment)
    }

    private companion object {
        const val PREFS_NAME = "lokeachess_time_control"
        const val KEY_BASE_TIME = "base_time"
        const val KEY_INCREMENT = "increment"
    }
}

/**
 * Formats a clock value as `mm:ss`, or `h:mm:ss` past one hour.
 *
 * Runs on every clock tick, so it builds the string directly instead of going through
 * `String.format`, which costs a `Formatter` allocation and locale lookup per call.
 */
fun formatClock(millis: Long): String {
    val safe = millis.coerceAtLeast(0L)
    val totalSeconds = (safe + 999L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        buildString(8 + digits(hours)) {
            append(hours)
            append(':')
            appendPadded(minutes)
            append(':')
            appendPadded(seconds)
        }
    } else {
        buildString(5) {
            appendPadded(minutes)
            append(':')
            appendPadded(seconds)
        }
    }
}

private fun digits(value: Long): Int {
    var remaining = value
    var count = 1
    while (remaining >= 10L) {
        remaining /= 10L
        count++
    }
    return count
}

private fun StringBuilder.appendPadded(value: Long) {
    if (value < 10L) append('0')
    append(value)
}
