package com.lokeachess.app.data

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

enum class PlayMode {
    OVER_THE_BOARD,
    VS_COMPUTER,
}

data class PlaySession(
    val mode: PlayMode = PlayMode.OVER_THE_BOARD,
    val bot: ChessBot? = null,
    val playerSide: ChessSide = ChessSide.WHITE,
    val clockConfig: ChessClockConfig = ChessClockConfig.RAPID_10_0,
    val variant: ChessVariant = ChessVariant.STANDARD,
    val difficulty: DifficultyLevel = DifficultyLevel.DEFAULT,
)

/**
 * In-memory session describing who the next game is against. The engine itself
 * remains the single source of truth for the game state.
 */
class PlaySessionRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _session = MutableStateFlow(read())
    val session: StateFlow<PlaySession> = _session.asStateFlow()

    fun startComputerGame(
        bot: ChessBot,
        playerSide: ChessSide,
        clockConfig: ChessClockConfig,
        variant: ChessVariant = ChessVariant.STANDARD,
        difficulty: DifficultyLevel = DifficultyLevel.DEFAULT,
    ) {
        save(
            PlaySession(
                mode = PlayMode.VS_COMPUTER,
                bot = bot,
                playerSide = playerSide,
                clockConfig = clockConfig,
                variant = variant,
                difficulty = difficulty,
            ),
        )
    }

    fun startOverTheBoardGame(
        clockConfig: ChessClockConfig,
        variant: ChessVariant = ChessVariant.STANDARD,
        difficulty: DifficultyLevel = DifficultyLevel.DEFAULT,
    ) {
        save(
            PlaySession(
                mode = PlayMode.OVER_THE_BOARD,
                bot = null,
                playerSide = ChessSide.WHITE,
                clockConfig = clockConfig,
                variant = variant,
                difficulty = difficulty,
            ),
        )
    }

    private fun save(session: PlaySession) {
        prefs.edit()
            .putString(KEY_MODE, session.mode.name)
            .putString(KEY_BOT, session.bot?.id)
            .putString(KEY_SIDE, session.playerSide.name)
            .putLong(KEY_BASE_TIME, session.clockConfig.baseTimeMs)
            .putLong(KEY_INCREMENT, session.clockConfig.incrementMs)
            .putString(KEY_VARIANT, session.variant.name)
            .putInt(KEY_DIFFICULTY, session.difficulty.level)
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
            null
        }
        return PlaySession(
            mode = mode,
            bot = if (mode == PlayMode.VS_COMPUTER) {
                BotCatalog.byId(prefs.getString(KEY_BOT, null) ?: "clara")
            } else {
                null
            },
            playerSide = side,
            clockConfig = ChessClockConfig(baseTimeMs = base, incrementMs = increment),
            variant = variant,
            difficulty = persistedDifficulty
                ?: if (mode == PlayMode.VS_COMPUTER) {
                    BotCatalog.byId(prefs.getString(KEY_BOT, null) ?: "clara").suggestedDifficulty
                } else {
                    DifficultyLevel.DEFAULT
                },
        )
    }

    private companion object {
        const val PREFS_NAME = "lokeachess_play_session"
        const val KEY_MODE = "mode"
        const val KEY_BOT = "bot"
        const val KEY_SIDE = "side"
        const val KEY_BASE_TIME = "base_time"
        const val KEY_INCREMENT = "increment"
        const val KEY_VARIANT = "variant"
        const val KEY_DIFFICULTY = "difficulty"
    }
}

data class PuzzleProgress(
    val streak: Int = 0,
    val solved: Int = 0,
)

class PuzzleProgressStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _progress = MutableStateFlow(
        PuzzleProgress(
            streak = prefs.getInt(KEY_STREAK, 0),
            solved = prefs.getInt(KEY_SOLVED, 0),
        ),
    )
    val progress: StateFlow<PuzzleProgress> = _progress.asStateFlow()

    fun recordSolved() {
        val next = PuzzleProgress(
            streak = _progress.value.streak + 1,
            solved = _progress.value.solved + 1,
        )
        prefs.edit().putInt(KEY_STREAK, next.streak).putInt(KEY_SOLVED, next.solved).apply()
        _progress.value = next
    }

    fun recordMissed() {
        val next = _progress.value.copy(streak = 0)
        prefs.edit().putInt(KEY_STREAK, next.streak).apply()
        _progress.value = next
    }

    private companion object {
        const val PREFS_NAME = "lokeachess_puzzles"
        const val KEY_STREAK = "streak"
        const val KEY_SOLVED = "solved"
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
