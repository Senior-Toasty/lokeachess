package com.lokeachess.app.ui.screens.play

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.TimeControlPreferences
import com.lokeachess.app.data.TimeControls
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

data class PlaySetupUiState(
    val sideIndex: Int = 0,
    val timeConfig: ChessClockConfig = ChessClockConfig.RAPID_10_0,
    val variantIndex: Int = 0,
    val difficultyIndex: Int = DifficultyLevel.DEFAULT.level - 1,
    val practiceMode: Boolean = false,
    val casual: Boolean = false,
    val fromPositionFen: String = "",
    val isStarting: Boolean = false,
    val errorMessage: String? = null,
    val previewPieces: List<BoardPieceModel> = emptyList(),
) {
    val timeControlLabel: String get() = TimeControls.displayName(timeConfig)
    val sideOptions: List<String> get() = listOf("White", "Black", "Random")
    val variant: ChessVariant get() = ChessVariant.entries[variantIndex.coerceIn(ChessVariant.entries.indices)]
    val difficulty: DifficultyLevel get() =
        DifficultyLevel.entries[difficultyIndex.coerceIn(DifficultyLevel.entries.indices)]

    val requiresFromPosition: Boolean get() = variant == ChessVariant.FROM_POSITION
    val supportsComputer: Boolean get() = !variant.isCustomRulesVariant
    val opponentName: String get() = difficulty.displayName
}

class PlaySetupViewModel(
    private val engine: ChessGameEngine,
    private val chessCore: ChessCoreGateway,
    private val sessionRepository: PlaySessionRepository,
    private val timeControlPreferences: TimeControlPreferences,
) : ViewModel() {

    private val initialSession = sessionRepository.session.value
    private val _state = MutableStateFlow(
        PlaySetupUiState(
            sideIndex = if (initialSession.playerSide == ChessSide.BLACK) 1 else 0,
            timeConfig = timeControlPreferences.config.value,
            variantIndex = ChessVariant.entries.indexOf(initialSession.variant).coerceAtLeast(0),
            difficultyIndex = initialSession.difficulty.level - 1,
            practiceMode = initialSession.practiceMode,
            casual = initialSession.casual,
            fromPositionFen = initialSession.fromPositionFen.orEmpty(),
        ),
    )
    val state: StateFlow<PlaySetupUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { loadPreview(_state.value) }
    }

    private suspend fun loadPreview(setup: PlaySetupUiState) {
        val pieces = when {
            setup.variant == ChessVariant.STANDARD -> chessCore.getStandardStartFen()
                .mapCatching { fen -> chessCore.inspectPosition(fen).getOrThrow().pieces }
            setup.variant == ChessVariant.FROM_POSITION -> {
                val fen = setup.fromPositionFen.trim()
                if (fen.isEmpty()) {
                    Result.success(emptyList())
                } else {
                    chessCore.inspectVariantPosition(ChessVariant.FROM_POSITION, fen)
                        .map { it.pieces }
                }
            }
            else -> chessCore.getVariantStartFen(setup.variant, System.nanoTime())
                .mapCatching { fen -> chessCore.inspectVariantPosition(setup.variant, fen).getOrThrow().pieces }
        }
        _state.update { it.copy(previewPieces = pieces.getOrDefault(emptyList())) }
    }

    fun selectSide(index: Int) {
        updateAndPersist { it.copy(sideIndex = index.coerceIn(0, 2), errorMessage = null) }
    }

    fun selectTime(config: ChessClockConfig) {
        timeControlPreferences.setConfig(config)
        updateAndPersist { it.copy(timeConfig = timeControlPreferences.config.value, errorMessage = null) }
    }

    fun selectVariant(index: Int) {
        val clamped = index.coerceIn(ChessVariant.entries.indices)
        val next = _state.value.copy(variantIndex = clamped, errorMessage = null)
        updateAndPersist { next }
        viewModelScope.launch { loadPreview(next) }
    }

    fun selectDifficulty(index: Int) {
        updateAndPersist {
            it.copy(
                difficultyIndex = index.coerceIn(DifficultyLevel.entries.indices),
                errorMessage = null,
            )
        }
    }

    fun setPracticeMode(enabled: Boolean) {
        updateAndPersist { it.copy(practiceMode = enabled, errorMessage = null) }
    }

    fun setCasual(enabled: Boolean) {
        updateAndPersist { it.copy(casual = enabled, errorMessage = null) }
    }

    fun setFromPositionFen(fen: String) {
        val next = _state.value.copy(fromPositionFen = fen, errorMessage = null)
        updateAndPersist { next }
        viewModelScope.launch { loadPreview(next) }
    }

    fun startMatch(onGameReady: () -> Unit) {
        val current = _state.value
        if (current.isStarting) return
        viewModelScope.launch {
            _state.update { it.copy(isStarting = true, errorMessage = null) }
            val playerSide = when (current.sideIndex) {
                0 -> ChessSide.WHITE
                1 -> ChessSide.BLACK
                else -> if (Random.nextBoolean()) ChessSide.WHITE else ChessSide.BLACK
            }
            val initialFen = if (current.requiresFromPosition) {
                current.fromPositionFen.trim().takeIf { it.isNotEmpty() } ?: run {
                    _state.update {
                        it.copy(isStarting = false, errorMessage = "Enter a valid FEN for From Position")
                    }
                    return@launch
                }
            } else {
                null
            }
            if (current.requiresFromPosition) {
                chessCore.inspectVariantPosition(ChessVariant.FROM_POSITION, initialFen!!)
                    .onFailure { error ->
                        _state.update {
                            it.copy(
                                isStarting = false,
                                errorMessage = error.message ?: "Invalid From Position FEN",
                            )
                        }
                        return@launch
                    }
            }
            val opponent = current.opponentName
            val whiteName = when {
                !current.supportsComputer -> "White"
                playerSide == ChessSide.WHITE -> PLAYER_NAME
                else -> opponent
            }
            val blackName = when {
                !current.supportsComputer -> "Black"
                playerSide == ChessSide.BLACK -> PLAYER_NAME
                else -> opponent
            }
            engine.createNewGame(
                whitePlayerName = whiteName,
                blackPlayerName = blackName,
                clockConfig = current.timeConfig,
                initialFen = initialFen,
                startClockImmediately = true,
                variant = current.variant,
                difficulty = current.difficulty,
            ).onSuccess {
                if (current.supportsComputer) {
                    sessionRepository.startComputerGame(
                        playerSide = playerSide,
                        clockConfig = current.timeConfig,
                        variant = current.variant,
                        difficulty = current.difficulty,
                        practiceMode = current.practiceMode,
                        casual = current.casual,
                        fromPositionFen = initialFen,
                    )
                } else {
                    sessionRepository.startOverTheBoardGame(
                        clockConfig = current.timeConfig,
                        variant = current.variant,
                        difficulty = current.difficulty,
                        fromPositionFen = initialFen,
                    )
                }
                _state.update { it.copy(isStarting = false) }
                onGameReady()
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        isStarting = false,
                        errorMessage = error.message ?: "Could not start the match",
                    )
                }
            }
        }
    }

    private fun updateAndPersist(transform: (PlaySetupUiState) -> PlaySetupUiState) {
        val next = transform(_state.value)
        _state.value = next
        sessionRepository.updateSetup(
            playerSide = when (next.sideIndex) {
                1 -> ChessSide.BLACK
                else -> ChessSide.WHITE
            },
            clockConfig = next.timeConfig,
            variant = next.variant,
            difficulty = next.difficulty,
            practiceMode = if (next.supportsComputer) next.practiceMode else false,
            casual = if (next.supportsComputer) next.casual else true,
            fromPositionFen = next.fromPositionFen.trim().takeIf { it.isNotEmpty() },
            mode = if (next.supportsComputer) {
                com.lokeachess.app.data.PlayMode.VS_COMPUTER
            } else {
                com.lokeachess.app.data.PlayMode.OVER_THE_BOARD
            },
        )
    }

    private companion object {
        const val PLAYER_NAME = "You"
    }
}
