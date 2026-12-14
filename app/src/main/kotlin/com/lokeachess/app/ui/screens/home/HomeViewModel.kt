package com.lokeachess.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.DailyPuzzle
import com.lokeachess.app.data.PlayMode
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.PuzzleProgressStore
import com.lokeachess.app.data.TimeControls
import com.lokeachess.app.ui.components.formatPuzzleTheme
import com.lokeachess.core.chess.catalog.PuzzleCatalog
import com.lokeachess.core.chess.catalog.PuzzleEntry
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val isStarting: Boolean = false,
    val errorMessage: String? = null,
    val playerName: String = "",
    val activeGame: ChessGameState? = null,
    val boardPieces: List<BoardPieceModel> = emptyList(),
    val dailyPuzzle: PuzzleEntry? = null,
    val dailyPuzzleDetail: String = "",
    val dailyPuzzlePieces: List<BoardPieceModel> = emptyList(),
    val streak: Int = 0,
    val selectedTimeControlId: String = "rapid_10_0",
    val opponentName: String = DifficultyLevel.DEFAULT.displayName,
    val yourTurn: Boolean = true,
) {
    val hasOngoingGame: Boolean get() = activeGame?.status == GameStatus.ONGOING

    val greeting: String
        get() {
            val named = playerName.isNotBlank() && playerName !in setOf("White", "Black", "You")
            return when {
                !hasOngoingGame -> if (named) "Your move, $playerName." else "Your move."
                !yourTurn -> "Game in progress"
                named -> "Your move, $playerName."
                else -> "Your move."
            }
        }
}

class HomeViewModel(
    private val engine: ChessGameEngine,
    private val chessCore: ChessCoreGateway,
    private val puzzleCatalog: PuzzleCatalog,
    private val progressStore: PuzzleProgressStore,
    private val sessionRepository: PlaySessionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()
    private var refreshJob: Job? = null

    private suspend fun <T> safeEngineCall(block: suspend () -> Result<T>): Result<T> =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Result.failure(t)
        }

    init {
        viewModelScope.launch {
            progressStore.progress.collect { progress ->
                _state.update { it.copy(streak = progress.streak) }
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val settings = engine.getSettings()
            val active = engine.activeGame.value ?: engine.restoreLatestOngoingGame().getOrNull()
            val startPieces = if (active != null) {
                active.position.pieces
            } else {
                chessCore.getStandardStartFen()
                    .mapCatching { fen -> chessCore.inspectPosition(fen).getOrThrow() }
                    .getOrNull()
                    ?.pieces
                    .orEmpty()
            }
            val daily = loadDailyPuzzle()
            val dailyPieces = daily?.let { puzzle ->
                chessCore.inspectPosition(puzzle.fen).getOrNull()?.pieces
            }.orEmpty()
            val session = sessionRepository.session.value
            val isComputerGame = session.mode == PlayMode.VS_COMPUTER
            val playerName = when {
                active == null -> settings.defaultWhitePlayerName
                isComputerGame && session.playerSide == ChessSide.BLACK -> active.blackPlayerName
                isComputerGame -> active.whitePlayerName
                active.position.turn == ChessSide.BLACK -> active.blackPlayerName
                else -> active.whitePlayerName
            }
            val yourTurn = active == null || !isComputerGame ||
                active.position.turn == session.playerSide
            _state.update {
                it.copy(
                    isLoading = false,
                    playerName = playerName,
                    activeGame = active,
                    boardPieces = startPieces,
                    dailyPuzzle = daily,
                    dailyPuzzleDetail = daily?.let(::describePuzzle).orEmpty(),
                    dailyPuzzlePieces = dailyPieces,
                    opponentName = session.difficulty.displayName,
                    streak = progressStore.progress.value.streak,
                    yourTurn = yourTurn,
                )
            }
        }
    }

    fun selectTimeControl(id: String) {
        _state.update { it.copy(selectedTimeControlId = id) }
    }

    fun startQuickMatch(onGameReady: () -> Unit) {
        val current = _state.value
        val session = sessionRepository.session.value
        if (current.hasOngoingGame && session.mode == PlayMode.VS_COMPUTER) {
            onGameReady()
            return
        }
        if (current.isStarting) return
        viewModelScope.launch {
            _state.update { it.copy(isStarting = true, errorMessage = null) }
            val preset = TimeControls.byId(current.selectedTimeControlId)
            val difficulty = session.difficulty
            val settings = engine.getSettings()
            val variant = settings.defaultVariant.takeUnless { it.requiresCustomFen }
                ?: ChessVariant.STANDARD
            safeEngineCall {
                engine.createNewGame(
                    whitePlayerName = "You",
                    blackPlayerName = difficulty.displayName,
                    clockConfig = preset.config,
                    startClockImmediately = true,
                    variant = variant,
                    difficulty = difficulty,
                )
            }.onSuccess {
                sessionRepository.startComputerGame(
                    playerSide = ChessSide.WHITE,
                    clockConfig = preset.config,
                    variant = variant,
                    difficulty = difficulty,
                    practiceMode = session.practiceMode,
                    casual = session.casual,
                )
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

    fun startOverTheBoard(onGameReady: () -> Unit) {
        val current = _state.value
        val session = sessionRepository.session.value
        if (current.hasOngoingGame && session.mode == PlayMode.OVER_THE_BOARD) {
            onGameReady()
            return
        }
        if (current.isStarting) return
        viewModelScope.launch {
            _state.update { it.copy(isStarting = true, errorMessage = null) }
            val settings = engine.getSettings()
            val preset = TimeControls.byId(current.selectedTimeControlId)
            val variant = settings.defaultVariant.takeUnless { it.requiresCustomFen }
                ?: ChessVariant.STANDARD
            safeEngineCall {
                engine.createNewGame(
                    whitePlayerName = settings.defaultWhitePlayerName,
                    blackPlayerName = settings.defaultBlackPlayerName,
                    clockConfig = preset.config,
                    startClockImmediately = true,
                    variant = variant,
                    difficulty = settings.defaultDifficulty,
                )
            }.onSuccess {
                sessionRepository.startOverTheBoardGame(
                    clockConfig = preset.config,
                    variant = variant,
                    difficulty = settings.defaultDifficulty,
                )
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

    fun continueGame(onGameReady: () -> Unit) {
        onGameReady()
    }

    private suspend fun loadDailyPuzzle(): PuzzleEntry? {
        if (!puzzleCatalog.isAvailable()) return null
        val offset = DailyPuzzle.offsetForDayOfYear(DailyPuzzle.dayOfYearNow())
        return puzzleCatalog.findPuzzles(limit = 1, offset = offset).getOrNull()?.firstOrNull()
    }

    private fun describePuzzle(puzzle: PuzzleEntry): String {
        val theme = puzzle.themes.firstOrNull()?.let(::formatPuzzleTheme)
        val id = puzzle.puzzleId.takeLast(3).trimStart('0').ifBlank { "—" }
        return listOfNotNull(theme, "#$id").joinToString(" · ")
    }
}
