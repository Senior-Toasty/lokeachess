package com.lokeachess.app.ui.screens.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.MoveSoundPlayer
import com.lokeachess.app.data.PlayMode
import com.lokeachess.app.data.PlaySession
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.ui.components.BoardGeometry
import com.lokeachess.app.ui.components.PendingPromotion
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.game.BoardOrientationMode
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.StockfishError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GameUiState(
    val game: ChessGameState? = null,
    val clock: ClockSnapshot? = null,
    val session: PlaySession = PlaySession(),
    val selectedSquare: String? = null,
    val legalDestinations: Set<String> = emptySet(),
    val pendingPromotion: PendingPromotion? = null,
    val isComputerThinking: Boolean = false,
    val errorMessage: String? = null,
    val flipped: Boolean = false,
    val orientationMode: BoardOrientationMode = BoardOrientationMode.AUTO_TURN,
    val manualOrientation: ChessSide = ChessSide.WHITE,
    val isLoading: Boolean = true,
) {
    val isComputerGame: Boolean get() = session.mode == PlayMode.VS_COMPUTER

    val playerSide: ChessSide get() = session.playerSide

    val bottomSide: ChessSide
        get() = when (orientationMode) {
            BoardOrientationMode.MANUAL_WHITE -> ChessSide.WHITE
            BoardOrientationMode.MANUAL_BLACK -> ChessSide.BLACK
            BoardOrientationMode.AUTO_TURN -> when {
                isComputerGame -> playerSide
                flipped -> ChessSide.BLACK
                else -> ChessSide.WHITE
            }
        }

    val isPlayerTurn: Boolean
        get() = game?.position?.turn == playerSide

    val canInteract: Boolean
        get() = game?.status == GameStatus.ONGOING && (!isComputerGame || isPlayerTurn) && !isComputerThinking
}

class GameViewModel(
    private val engine: ChessGameEngine,
    private val sessionRepository: PlaySessionRepository,
    private val preferences: ThemePreferencesRepository,
) : ViewModel() {

    private val soundPlayer = MoveSoundPlayer()
    private var computerMoveInFlight = false

    private val _state = MutableStateFlow(GameUiState())
    val state: StateFlow<GameUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            engine.activeGame.collect { game ->
                _state.update { current ->
                    val plyChanged = game?.currentPly != current.game?.currentPly
                    current.copy(
                        game = game,
                        isLoading = false,
                        selectedSquare = if (plyChanged) null else current.selectedSquare,
                        legalDestinations = if (plyChanged) emptySet() else current.legalDestinations,
                    )
                }
            }
        }
        viewModelScope.launch {
            engine.clockFlow.collect { clock -> _state.update { it.copy(clock = clock) } }
        }
        viewModelScope.launch {
            sessionRepository.session.collect { session ->
                _state.update {
                    it.copy(
                        session = session,
                        flipped = session.mode == PlayMode.VS_COMPUTER && session.playerSide == ChessSide.BLACK,
                    )
                }
            }
        }
        viewModelScope.launch {
            val settings = engine.getSettings()
            _state.update {
                it.copy(
                    orientationMode = settings.boardOrientationMode,
                    manualOrientation = settings.manualBoardOrientation,
                )
            }
        }
        viewModelScope.launch {
            val active = engine.activeGame.value ?: engine.restoreLatestOngoingGame().getOrNull()
            if (active == null) {
                createGameForSession()
            }
            maybePlayComputerMove()
        }
    }

    fun onSquareClick(square: String) {
        val current = _state.value
        val game = current.game ?: return
        if (!current.canInteract || current.pendingPromotion != null) return

        val selected = current.selectedSquare
        if (selected == null) {
            selectIfOwnPiece(square)
            return
        }
        if (square == selected) {
            clearSelection()
            return
        }

        val moves = engine.legalMovesFrom(selected)
        if (moves.any { it.toSquare == square }) {
            val promotions = BoardGeometry.promotionOptions(selected, square, moves)
            if (promotions.isNotEmpty()) {
                _state.update {
                    it.copy(pendingPromotion = PendingPromotion(selected, square, promotions))
                }
            } else {
                submitMove(selected, square, null)
            }
            return
        }
        selectIfOwnPiece(square)
    }

    fun choosePromotion(role: ChessPieceRole) {
        val pending = _state.value.pendingPromotion ?: return
        submitMove(pending.fromSquare, pending.toSquare, role)
    }

    fun cancelPromotion() {
        _state.update { it.copy(pendingPromotion = null, selectedSquare = null, legalDestinations = emptySet()) }
    }

    fun undo() {
        viewModelScope.launch {
            engine.undo().onSuccess {
                clearSelection()
                maybePlayComputerMove()
            }.onFailure(::showError)
        }
    }

    fun redo() {
        viewModelScope.launch {
            engine.redo().onSuccess {
                clearSelection()
                maybePlayComputerMove()
            }.onFailure(::showError)
        }
    }

    fun resign(side: ChessSide) {
        viewModelScope.launch {
            engine.resign(side).onFailure(::showError)
        }
    }

    fun acceptDraw() {
        viewModelScope.launch { engine.acceptDrawAgreement().onFailure(::showError) }
    }

    fun claimThreefold() {
        viewModelScope.launch { engine.claimThreefoldRepetition().onFailure(::showError) }
    }

    fun claimFiftyMove() {
        viewModelScope.launch { engine.claimFiftyMoveDraw().onFailure(::showError) }
    }

    fun pauseClock() {
        viewModelScope.launch { engine.pauseClock().onFailure(::showError) }
    }

    fun resumeClock() {
        viewModelScope.launch { engine.resumeClock().onFailure(::showError) }
    }

    fun toggleFlip() {
        val next = if (_state.value.bottomSide == ChessSide.WHITE) ChessSide.BLACK else ChessSide.WHITE
        setManualOrientation(next)
    }

    fun setOrientationMode(mode: BoardOrientationMode) {
        viewModelScope.launch {
            val current = engine.getSettings()
            engine.saveSettings(current.copy(boardOrientationMode = mode))
            _state.update { it.copy(orientationMode = mode) }
        }
    }

    fun setManualOrientation(side: ChessSide) {
        viewModelScope.launch {
            val current = engine.getSettings()
            engine.saveSettings(
                current.copy(
                    boardOrientationMode = if (side == ChessSide.WHITE) {
                        BoardOrientationMode.MANUAL_WHITE
                    } else {
                        BoardOrientationMode.MANUAL_BLACK
                    },
                    manualBoardOrientation = side,
                ),
            )
            _state.update {
                it.copy(
                    orientationMode = if (side == ChessSide.WHITE) {
                        BoardOrientationMode.MANUAL_WHITE
                    } else {
                        BoardOrientationMode.MANUAL_BLACK
                    },
                    manualOrientation = side,
                )
            }
        }
    }

    fun startNewGame() {
        viewModelScope.launch { createGameForSession() }
    }

    fun onAppBackgrounded() {
        viewModelScope.launch { engine.onAppBackgrounded() }
    }

    fun onAppForegrounded() {
        viewModelScope.launch {
            engine.onAppForegrounded()
            maybePlayComputerMove()
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun selectIfOwnPiece(square: String) {
        val game = _state.value.game ?: return
        val piece = BoardGeometry.pieceAt(game.position.pieces, square)
        if (piece != null && piece.side == game.position.turn) {
            val moves = engine.legalMovesFrom(square)
            _state.update {
                it.copy(
                    selectedSquare = square,
                    legalDestinations = BoardGeometry.destinationSquares(square, moves),
                )
            }
        } else {
            clearSelection()
        }
    }

    private fun clearSelection() {
        _state.update { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
    }

    private fun submitMove(from: String, to: String, promotion: ChessPieceRole?) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    pendingPromotion = null,
                    selectedSquare = null,
                    legalDestinations = emptySet(),
                    errorMessage = null,
                )
            }
            engine.submitMove(from, to, promotion).onSuccess {
                if (preferences.state.value.moveSounds) soundPlayer.playMove()
                maybePlayComputerMove()
            }.onFailure(::showError)
        }
    }

    fun resumeComputerIfNeeded() {
        maybePlayComputerMove()
    }

    private fun maybePlayComputerMove() {
        val current = _state.value
        val session = sessionRepository.session.value
        val game = engine.activeGame.value ?: return
        val bot = session.bot ?: return
        if (session.mode != PlayMode.VS_COMPUTER) return
        if (game.status != GameStatus.ONGOING) return
        if (game.position.turn == session.playerSide) return
        if (computerMoveInFlight) return

        computerMoveInFlight = true
        viewModelScope.launch {
            _state.update { it.copy(isComputerThinking = true, errorMessage = null) }
            val config = session.difficulty.engineConfig().copy(presetName = bot.name)
            val result = engine.requestComputerMove(config)
            computerMoveInFlight = false
            _state.update { it.copy(isComputerThinking = false) }
            result.onFailure { error ->
                if (error is StockfishError.UnsupportedConfiguration) {
                    playFallbackComputerMove()
                } else if (error !is StockfishError.SearchCancelled) {
                    _state.update {
                        it.copy(errorMessage = "Stockfish: ${error.message ?: "search failed"}")
                    }
                }
            }
        }
    }

    private suspend fun playFallbackComputerMove() {
        val game = engine.activeGame.value ?: return
        val moves = game.position.legalMoves
        if (moves.isEmpty()) return
        engine.submitUciMove(moves.random().uci).onFailure(::showError)
    }

    private suspend fun createGameForSession() {
        val session = sessionRepository.session.value
        val game = _state.value.game
        val bot = session.bot
        val whiteName: String
        val blackName: String
        if (session.mode == PlayMode.VS_COMPUTER && bot != null) {
            whiteName = if (session.playerSide == ChessSide.WHITE) "You" else bot.name
            blackName = if (session.playerSide == ChessSide.BLACK) "You" else bot.name
        } else {
            whiteName = game?.whitePlayerName ?: "Player 1"
            blackName = game?.blackPlayerName ?: "Player 2"
        }
        engine.createNewGame(
            whitePlayerName = whiteName,
            blackPlayerName = blackName,
            clockConfig = session.clockConfig,
            startClockImmediately = true,
            variant = session.variant,
            difficulty = session.difficulty,
        ).onSuccess {
            clearSelection()
            maybePlayComputerMove()
        }.onFailure(::showError)
    }

    private fun showError(error: Throwable) {
        _state.update { it.copy(errorMessage = error.message ?: "Something went wrong") }
    }

    override fun onCleared() {
        soundPlayer.release()
        super.onCleared()
    }
}
