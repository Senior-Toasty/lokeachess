package com.lokeachess.app.ui.screens.puzzles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.DailyPuzzle
import com.lokeachess.app.data.PuzzleProgressStore
import com.lokeachess.app.ui.components.BoardGeometry
import com.lokeachess.app.ui.components.PendingPromotion
import com.lokeachess.app.ui.components.formatPuzzleTheme
import com.lokeachess.app.ui.components.uciSquares
import com.lokeachess.core.chess.catalog.PuzzleCatalog
import com.lokeachess.core.chess.catalog.PuzzleEntry
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PuzzleStatus {
    LOADING,
    READY,
    SOLVED,
    UNAVAILABLE,
}

data class PuzzleUiState(
    val isLoading: Boolean = true,
    val puzzle: PuzzleEntry? = null,
    val position: ChessPositionSnapshot? = null,
    val solverSide: ChessSide? = null,
    val selectedSquare: String? = null,
    val legalDestinations: Set<String> = emptySet(),
    val lastMoveSquares: Set<String> = emptySet(),
    val hintSquare: String? = null,
    val pendingPromotion: PendingPromotion? = null,
    val status: PuzzleStatus = PuzzleStatus.LOADING,
    val message: String = "",
    val errorMessage: String? = null,
    val streak: Int = 0,
    val solvedCount: Int = 0,
) {
    val isInteractive: Boolean
        get() = status == PuzzleStatus.READY && pendingPromotion == null

    val promptTitle: String
        get() {
            position ?: return "Daily puzzle"
            val side = if (solverSide == ChessSide.BLACK) "Black" else "White"
            val themes = puzzle?.themes?.take(2)?.joinToString(" · ") { formatPuzzleTheme(it) }.orEmpty()
            return if (themes.isBlank()) "$side to move" else "$side to move · $themes"
        }

    val shortId: String
        get() = puzzle?.puzzleId?.takeLast(5)?.trimStart('0').orEmpty().ifBlank { "—" }
}

class PuzzleViewModel(
    private val catalog: PuzzleCatalog,
    private val chessCore: ChessCoreGateway,
    private val progressStore: PuzzleProgressStore,
) : ViewModel() {

    private val _state = MutableStateFlow(PuzzleUiState())
    val state: StateFlow<PuzzleUiState> = _state.asStateFlow()

    private var expectedIndex = 0
    private var wrongAttemptRecorded = false
    private var loadJob: Job? = null
    private var moveJob: Job? = null

    init {
        viewModelScope.launch {
            progressStore.progress.collect { progress ->
                _state.update { it.copy(streak = progress.streak, solvedCount = progress.solved) }
            }
        }
        loadDaily()
    }

    fun loadDaily() {
        loadPuzzle(daily = true)
    }

    fun loadNext() {
        loadPuzzle(daily = false)
    }

    fun onSquareClick(square: String) {
        val current = _state.value
        val position = current.position ?: return
        if (!current.isInteractive) return

        val selected = current.selectedSquare
        if (selected == null) {
            selectIfOwnPiece(square)
            return
        }
        if (square == selected) {
            clearSelection()
            return
        }
        val moves = position.legalMoves.filter { it.fromSquare == selected }
        if (moves.any { it.toSquare == square }) {
            val promotions = BoardGeometry.promotionOptions(selected, square, position.legalMoves)
            if (promotions.isNotEmpty()) {
                _state.update {
                    it.copy(pendingPromotion = PendingPromotion(selected, square, promotions))
                }
            } else {
                attemptMove(selected, square, null)
            }
            return
        }
        selectIfOwnPiece(square)
    }

    fun choosePromotion(role: ChessPieceRole) {
        val pending = _state.value.pendingPromotion ?: return
        attemptMove(pending.fromSquare, pending.toSquare, role)
    }

    fun cancelPromotion() {
        _state.update { it.copy(pendingPromotion = null, selectedSquare = null, legalDestinations = emptySet()) }
    }

    fun requestHint() {
        val puzzle = _state.value.puzzle ?: return
        val expected = puzzle.movesUci.getOrNull(expectedIndex) ?: return
        val from = expected.take(2)
        _state.update {
            it.copy(
                hintSquare = from,
                message = "Look at the piece on $from.",
            )
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun selectIfOwnPiece(square: String) {
        val position = _state.value.position ?: return
        val piece = BoardGeometry.pieceAt(position.pieces, square)
        if (piece != null && piece.side == position.turn) {
            val destinations = BoardGeometry.destinationSquares(
                square,
                position.legalMoves,
            )
            _state.update {
                it.copy(selectedSquare = square, legalDestinations = destinations, hintSquare = null)
            }
        } else {
            clearSelection()
        }
    }

    private fun clearSelection() {
        _state.update { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
    }

    private fun attemptMove(from: String, to: String, promotion: ChessPieceRole?) {
        val puzzle = _state.value.puzzle ?: return
        val expected = puzzle.movesUci.getOrNull(expectedIndex) ?: return
        if (!isSolutionMove(expected, from, to, promotion)) {
            if (!wrongAttemptRecorded) {
                wrongAttemptRecorded = true
                progressStore.recordMissed()
            }
            _state.update {
                it.copy(
                    pendingPromotion = null,
                    selectedSquare = null,
                    legalDestinations = emptySet(),
                    message = "That is not the move. Try again.",
                )
            }
            return
        }
        moveJob?.cancel()
        moveJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    pendingPromotion = null,
                    selectedSquare = null,
                    legalDestinations = emptySet(),
                    hintSquare = null,
                    message = "Good move…",
                )
            }
            val playerMove = buildUciMove(from, to, promotion ?: solutionPromotion(expected))
            val afterPlayer = applyMove(_state.value.position, playerMove) ?: return@launch
            expectedIndex += 1
            var position = afterPlayer
            var lastMove = uciSquares(playerMove)

            if (expectedIndex >= puzzle.movesUci.size) {
                finishSolved(position, lastMove)
                return@launch
            }

            val reply = puzzle.movesUci[expectedIndex]
            val afterReply = applyMove(position, reply)
            if (afterReply == null) {
                finishSolved(position, lastMove)
                return@launch
            }
            position = afterReply
            lastMove = uciSquares(reply)
            expectedIndex += 1

            if (expectedIndex >= puzzle.movesUci.size) {
                finishSolved(position, lastMove)
            } else {
                _state.update {
                    it.copy(
                        position = position,
                        lastMoveSquares = lastMove,
                        status = PuzzleStatus.READY,
                        message = "Keep going — ${sideToMove(position)} to move.",
                    )
                }
            }
        }
    }

    private fun finishSolved(position: ChessPositionSnapshot, lastMove: Set<String>) {
        progressStore.recordSolved()
        _state.update {
            it.copy(
                position = position,
                lastMoveSquares = lastMove,
                status = PuzzleStatus.SOLVED,
                message = "Solved! Nice work.",
            )
        }
    }

    private suspend fun applyMove(
        position: ChessPositionSnapshot?,
        uci: String,
    ): ChessPositionSnapshot? {
        if (position == null) return null
        return chessCore.applyUciMove(position.fen, uci).getOrNull()?.positionAfter.also { result ->
            if (result == null) {
                _state.update {
                    it.copy(errorMessage = "The puzzle data contains an illegal move ($uci).")
                }
            }
        }
    }

    private fun loadPuzzle(daily: Boolean) {
        loadJob?.cancel()
        moveJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    status = PuzzleStatus.LOADING,
                    errorMessage = null,
                    selectedSquare = null,
                    legalDestinations = emptySet(),
                    pendingPromotion = null,
                    hintSquare = null,
                )
            }
            if (!catalog.isAvailable()) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        status = PuzzleStatus.UNAVAILABLE,
                        errorMessage = "The puzzle database is not available in this build.",
                    )
                }
                return@launch
            }
            val puzzle = if (daily) {
                val offset = DailyPuzzle.offsetForDayOfYear(DailyPuzzle.dayOfYearNow())
                catalog.findPuzzles(limit = 1, offset = offset).getOrNull()?.firstOrNull()
            } else {
                catalog.getRandomPuzzle().getOrNull()
            }
            if (puzzle == null) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        status = PuzzleStatus.UNAVAILABLE,
                        errorMessage = "No puzzles were found in the database.",
                    )
                }
                return@launch
            }
            if (puzzle.movesUci.isEmpty()) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        status = PuzzleStatus.UNAVAILABLE,
                        errorMessage = "This puzzle has no recorded solution.",
                    )
                }
                return@launch
            }
            val start = chessCore.inspectPosition(puzzle.fen).getOrNull()
            if (start == null) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        status = PuzzleStatus.UNAVAILABLE,
                        errorMessage = "This puzzle position could not be loaded.",
                    )
                }
                return@launch
            }
            expectedIndex = 0
            wrongAttemptRecorded = false
            var position = start
            var lastMove = emptySet<String>()
            if (puzzle.movesUci.size > 1) {
                val setup = puzzle.movesUci[0]
                val applied = chessCore.applyUciMove(start.fen, setup).getOrNull()
                if (applied == null) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            status = PuzzleStatus.UNAVAILABLE,
                            errorMessage = "The puzzle setup move could not be applied.",
                        )
                    }
                    return@launch
                }
                position = applied.positionAfter
                lastMove = uciSquares(setup)
                expectedIndex = 1
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    puzzle = puzzle,
                    position = position,
                    solverSide = position.turn,
                    lastMoveSquares = lastMove,
                    status = PuzzleStatus.READY,
                    message = "Find the best move for ${sideToMove(position)}.",
                )
            }
        }
    }

    private fun sideToMove(position: ChessPositionSnapshot): String =
        if (position.turn == ChessSide.WHITE) "White" else "Black"
}
