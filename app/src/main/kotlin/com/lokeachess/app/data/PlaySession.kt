package com.lokeachess.app.data

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

enum class PlayMode {
    OVER_THE_BOARD,
    VS_COMPUTER,
}

data class PlaySession(
    val mode: PlayMode = PlayMode.OVER_THE_BOARD,
    val playerSide: ChessSide = ChessSide.WHITE,
    val clockConfig: ChessClockConfig = ChessClockConfig.RAPID_10_0,
    val variant: ChessVariant = ChessVariant.STANDARD,
    val difficulty: DifficultyLevel = DifficultyLevel.DEFAULT,
    val practiceMode: Boolean = false,
    val casual: Boolean = false,
    val fromPositionFen: String? = null,
) {
    val opponentName: String get() = difficulty.displayName
}

/**
 * Persisted computer/over-the-board setup. The engine remains the single source
 * of truth for the game state; this repository only remembers user choices.
 */
class PlaySessionRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val legacyPreferences = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
    private val _session = MutableStateFlow(read())
    val session: StateFlow<PlaySession> = _session.asStateFlow()

    init {
        val hadLegacyBot = legacyDifficulty() != null
        prefs.edit().remove(KEY_LEGACY_BOT).apply()
        legacyPreferences.edit().remove(KEY_LEGACY_BOT).apply()
        if (hadLegacyBot && !prefs.contains(KEY_DIFFICULTY)) {
            save(_session.value)
        }
    }

    fun updateSetup(
        playerSide: ChessSide,
        clockConfig: ChessClockConfig,
        variant: ChessVariant,
        difficulty: DifficultyLevel,
        practiceMode: Boolean,
        casual: Boolean,
        fromPositionFen: String? = null,
        mode: PlayMode = PlayMode.VS_COMPUTER,
    ) {
        save(
            _session.value.copy(
                mode = mode,
                playerSide = playerSide,
                clockConfig = clockConfig,
                variant = variant,
                difficulty = difficulty,
                practiceMode = practiceMode,
                casual = casual,
                fromPositionFen = fromPositionFen,
            ),
        )
    }

    fun startComputerGame(
        playerSide: ChessSide,
        clockConfig: ChessClockConfig,
        variant: ChessVariant = ChessVariant.STANDARD,
        difficulty: DifficultyLevel = DifficultyLevel.DEFAULT,
        practiceMode: Boolean = false,
        casual: Boolean = false,
        fromPositionFen: String? = null,
    ) {
        updateSetup(
            playerSide = playerSide,
            clockConfig = clockConfig,
            variant = variant,
            difficulty = difficulty,
            practiceMode = practiceMode,
            casual = casual,
            fromPositionFen = fromPositionFen,
        )
    }

    fun startOverTheBoardGame(
        clockConfig: ChessClockConfig,
        variant: ChessVariant = ChessVariant.STANDARD,
        difficulty: DifficultyLevel = DifficultyLevel.DEFAULT,
        fromPositionFen: String? = null,
    ) {
        save(
            PlaySession(
                mode = PlayMode.OVER_THE_BOARD,
                playerSide = ChessSide.WHITE,
                clockConfig = clockConfig,
                variant = variant,
                difficulty = difficulty,
                practiceMode = false,
                casual = true,
                fromPositionFen = fromPositionFen,
            ),
        )
    }

    private fun save(session: PlaySession) {
        prefs.edit()
            .putString(KEY_MODE, session.mode.name)
            .putString(KEY_SIDE, session.playerSide.name)
            .putLong(KEY_BASE_TIME, session.clockConfig.baseTimeMs)
            .putLong(KEY_INCREMENT, session.clockConfig.incrementMs)
            .putString(KEY_VARIANT, session.variant.name)
            .putInt(KEY_DIFFICULTY, session.difficulty.level)
            .putBoolean(KEY_PRACTICE, session.practiceMode)
            .putBoolean(KEY_CASUAL, session.casual)
            .putString(KEY_FROM_FEN, session.fromPositionFen)
            .apply()
        _session.value = session
    }

    private fun read(): PlaySession {
        val mode = prefs.getString(KEY_MODE, null)
            ?.let { name -> PlayMode.entries.firstOrNull { it.name == name } }
            ?: PlayMode.OVER_THE_BOARD
        val side = prefs.getString(KEY_SIDE, null)
            ?.let { name -> ChessSide.entries.firstOrNull { it.name == name } }
            ?: ChessSide.WHITE
        val base = prefs.getLong(KEY_BASE_TIME, ChessClockConfig.RAPID_10_0.baseTimeMs)
        val increment = prefs.getLong(KEY_INCREMENT, ChessClockConfig.RAPID_10_0.incrementMs)
        val variant = prefs.getString(KEY_VARIANT, null)
            ?.let { name -> ChessVariant.entries.firstOrNull { it.name == name } }
            ?: ChessVariant.STANDARD
        val persistedDifficulty = if (prefs.contains(KEY_DIFFICULTY)) {
            DifficultyLevel.fromLevel(prefs.getInt(KEY_DIFFICULTY, DifficultyLevel.DEFAULT.level))
        } else {
            legacyDifficulty()
        }
        return PlaySession(
            mode = mode,
            playerSide = side,
            clockConfig = ChessClockConfig(baseTimeMs = base, incrementMs = increment),
            variant = variant,
            difficulty = persistedDifficulty ?: DifficultyLevel.DEFAULT,
            practiceMode = prefs.getBoolean(KEY_PRACTICE, false),
            casual = prefs.getBoolean(KEY_CASUAL, false),
            fromPositionFen = prefs.getString(KEY_FROM_FEN, null),
        )
    }

    private fun legacyDifficulty(): DifficultyLevel? {
        val botId = prefs.getString(KEY_LEGACY_BOT, null)
            ?: legacyPreferences.getString(KEY_LEGACY_BOT, null)
            ?: return null
        return legacyDifficultyLevel(botId)
    }

    private companion object {
        const val PREFS_NAME = "lokeachess_play_session"
        const val LEGACY_PREFS_NAME = "lokeachess_preferences"
        const val KEY_MODE = "mode"
        const val KEY_LEGACY_BOT = "bot_id"
        const val KEY_SIDE = "side"
        const val KEY_BASE_TIME = "base_time"
        const val KEY_INCREMENT = "increment"
        const val KEY_VARIANT = "variant"
        const val KEY_DIFFICULTY = "difficulty"
        const val KEY_PRACTICE = "practice_mode"
        const val KEY_CASUAL = "casual"
        const val KEY_FROM_FEN = "from_position_fen"

    }
}

internal fun legacyDifficultyLevel(botId: String?): DifficultyLevel? =
    when (botId) {
        "pip" -> DifficultyLevel.LEVEL_2
        "clara" -> DifficultyLevel.LEVEL_4
        "milo" -> DifficultyLevel.LEVEL_5
        "nora" -> DifficultyLevel.LEVEL_7
        "theo" -> DifficultyLevel.LEVEL_9
        "iris" -> DifficultyLevel.LEVEL_10
        "atlas" -> DifficultyLevel.LEVEL_11
        "vega" -> DifficultyLevel.LEVEL_12
        else -> null
    }

data class PuzzleProgress(
    val streak: Int = 0,
    val solved: Int = 0,
    val attempts: Int = 0,
    val bestStorm: Int = 0,
)

@Serializable
data class PuzzleAttempt(
    val puzzleId: String,
    val theme: String? = null,
    val solved: Boolean,
    val timestamp: Long,
)

class PuzzleProgressStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _progress = MutableStateFlow(
        PuzzleProgress(
            streak = prefs.getInt(KEY_STREAK, 0),
            solved = prefs.getInt(KEY_SOLVED, 0),
            attempts = prefs.getInt(KEY_ATTEMPTS, 0),
            bestStorm = prefs.getInt(KEY_BEST_STORM, 0),
        ),
    )
    val progress: StateFlow<PuzzleProgress> = _progress.asStateFlow()
    private val _history = MutableStateFlow(readHistory())
    val history: StateFlow<List<PuzzleAttempt>> = _history.asStateFlow()

    fun recordSolved(
        puzzleId: String? = null,
        theme: String? = null,
        stormScore: Int? = null,
    ) {
        val current = _progress.value
        val next = current.copy(
            streak = current.streak + 1,
            solved = current.solved + 1,
            attempts = current.attempts + 1,
            bestStorm = maxOf(current.bestStorm, stormScore ?: current.bestStorm),
        )
        prefs.edit()
            .putInt(KEY_STREAK, next.streak)
            .putInt(KEY_SOLVED, next.solved)
            .putInt(KEY_ATTEMPTS, next.attempts)
            .putInt(KEY_BEST_STORM, next.bestStorm)
            .apply()
        _progress.value = next
        appendHistory(puzzleId, theme, solved = true)
    }

    fun recordMissed(puzzleId: String? = null, theme: String? = null) {
        val current = _progress.value
        val next = current.copy(streak = 0, attempts = current.attempts + 1)
        prefs.edit().putInt(KEY_STREAK, next.streak).putInt(KEY_ATTEMPTS, next.attempts).apply()
        _progress.value = next
        appendHistory(puzzleId, theme, solved = false)
    }

    private fun appendHistory(puzzleId: String?, theme: String?, solved: Boolean) {
        if (puzzleId.isNullOrBlank()) return
        val entry = PuzzleAttempt(
            puzzleId = puzzleId,
            theme = theme,
            solved = solved,
            timestamp = System.currentTimeMillis(),
        )
        val next = (listOf(entry) + _history.value).take(MAX_HISTORY)
        _history.value = next
        prefs.edit().putString(KEY_HISTORY, json.encodeToString(next)).apply()
    }

    private fun readHistory(): List<PuzzleAttempt> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<PuzzleAttempt>>(raw)
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREFS_NAME = "lokeachess_puzzles"
        const val KEY_STREAK = "streak"
        const val KEY_SOLVED = "solved"
        const val KEY_ATTEMPTS = "attempts"
        const val KEY_BEST_STORM = "best_storm"
        const val KEY_HISTORY = "history"
        const val MAX_HISTORY = 100
    }
}

object DailyPuzzle {
    fun dayOfYearNow(): Int = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)

    fun offsetForDayOfYear(dayOfYear: Int): Int = (dayOfYear - 1).coerceAtLeast(0)
}

/**
 * Lightweight move feedback. Uses a short system tone so no audio assets are
 * required; the theme picker toggle controls whether it plays.
 */
class MoveSoundPlayer {
    private var toneGenerator: ToneGenerator? = null

    fun playMove() {
        runCatching {
            val generator = toneGenerator ?: ToneGenerator(AudioManager.STREAM_MUSIC, 35).also {
                toneGenerator = it
            }
            generator.startTone(ToneGenerator.TONE_PROP_BEEP, 40)
        }
    }

    fun release() {
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }
}
