package com.lokeachess.app.ui.screens.puzzles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.DailyPuzzle
import com.lokeachess.app.data.PuzzleAttempt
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PuzzleStatus {
    LOADING,
    READY,
    SOLVED,
    FAILED,
    UNAVAILABLE,
}

enum class PuzzleScreenMode {
    MENU,
    THEMES,
    DASHBOARD,
    HISTORY,
    SOLVER,
}

enum class PuzzleRunMode {
    DAILY,
    STREAK,
    STORM,
    THEME,
    HEALTHY_MIX,
}

data class PuzzleThemeGroup(
    val title: String,
    val themes: List<String>,
)

data class PuzzleUiState(
    val screenMode: PuzzleScreenMode = PuzzleScreenMode.MENU,
    val runMode: PuzzleRunMode = PuzzleRunMode.DAILY,
    val selectedTheme: String? = null,
    val themes: List<String> = emptyList(),
    val themeGroups: List<PuzzleThemeGroup> = emptyList(),
    val dailyPuzzle: PuzzleEntry? = null,
    val dailyPosition: ChessPositionSnapshot? = null,
    val healthyPuzzle: PuzzleEntry? = null,
    val healthyPosition: ChessPositionSnapshot? = null,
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
    val menuMessage: String? = null,
    val streak: Int = 0,
    val solvedCount: Int = 0,
    val attempts: Int = 0,
    val bestStorm: Int = 0,
    val history: List<PuzzleAttempt> = emptyList(),
    val stormRemainingSeconds: Int = 180,
    val stormSolved: Int = 0,
    val stormActive: Boolean = false,
) {
    val isInteractive: Boolean
        get() = screenMode == PuzzleScreenMode.SOLVER &&
            status == PuzzleStatus.READY &&
            pendingPromotion == null

    val promptTitle: String
        get() {
            position ?: return "Puzzle"
            val side = if (solverSide == ChessSide.BLACK) "Black" else "White"
            val themes = puzzle?.themes?.take(2)?.joinToString(" · ") { formatPuzzleTheme(it) }.orEmpty()
            return if (themes.isBlank()) "$side to move" else "$side to move · $themes"
        }

    val shortId: String
        get() = puzzle?.puzzleId?.takeLast(5)?.trimStart('0').orEmpty().ifBlank { "—" }

    val accuracyPercent: Int
        get() = if (attempts <= 0) 0 else (solvedCount * 100 / attempts).coerceIn(0, 100)

    val runLabel: String
        get() = when (runMode) {
            PuzzleRunMode.DAILY -> "Puzzle of the day"
            PuzzleRunMode.STREAK -> "Puzzle streak"
            PuzzleRunMode.STORM -> "Puzzle storm"
            PuzzleRunMode.THEME -> selectedTheme?.let(::formatPuzzleTheme) ?: "Theme"
            PuzzleRunMode.HEALTHY_MIX -> "Healthy mix"
        }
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
    private var stormJob: Job? = null

    init {
        viewModelScope.launch {
            progressStore.progress.collect { progress ->
                _state.update {
                    it.copy(
                        streak = progress.streak,
                        solvedCount = progress.solved,
                        attempts = progress.attempts,
                        bestStorm = progress.bestStorm,
                    )
                }
            }
        }
        viewModelScope.launch {
            progressStore.history.collect { history ->
                _state.update { it.copy(history = history) }
            }
        }
        loadMenu()
    }

    fun loadMenu() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    screenMode = PuzzleScreenMode.MENU,
                    errorMessage = null,
                    menuMessage = null,
                )
            }
            if (!catalog.isAvailable()) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "The puzzle database is not available in this build.",
                    )
                }
                return@launch
            }
            val themes = catalog.listThemes().getOrElse { emptyList() }
            val dailyOffset = DailyPuzzle.offsetForDayOfYear(DailyPuzzle.dayOfYearNow())
            val daily = catalog.findPuzzles(limit = 1, offset = dailyOffset).getOrNull()?.firstOrNull()
                ?: catalog.getRandomPuzzle().getOrNull()
            val healthy = catalog.getRandomPuzzle().getOrNull()
            _state.update {
                it.copy(
                    isLoading = false,
                    themes = themes,
                    themeGroups = groupPuzzleThemes(themes),
                    dailyPuzzle = daily,
                    dailyPosition = daily?.let { puzzle -> inspect(puzzle) },
                    healthyPuzzle = healthy,
                    healthyPosition = healthy?.let { puzzle -> inspect(puzzle) },
                    errorMessage = null,
                )
            }
        }
    }

    fun openThemes() {
        _state.update { it.copy(screenMode = PuzzleScreenMode.THEMES, menuMessage = null) }
    }

    fun openDashboard() {
        _state.update { it.copy(screenMode = PuzzleScreenMode.DASHBOARD, menuMessage = null) }
    }

    fun openHistory() {
        _state.update { it.copy(screenMode = PuzzleScreenMode.HISTORY, menuMessage = null) }
    }

    fun backToMenu() {
        stormJob?.cancel()
        loadJob?.cancel()
        moveJob?.cancel()
        _state.update {
            it.copy(
                screenMode = PuzzleScreenMode.MENU,
                stormActive = false,
                status = PuzzleStatus.LOADING,
                pendingPromotion = null,
                selectedSquare = null,
                legalDestinations = emptySet(),
            )
        }
    }

    fun startDaily() = startRun(PuzzleRunMode.DAILY, null)

    fun startHealthyMix() = startRun(PuzzleRunMode.HEALTHY_MIX, null)

    fun startStreak() = startRun(PuzzleRunMode.STREAK, null)

    fun startStorm() {
        stormJob?.cancel()
        _state.update {
            it.copy(
                stormRemainingSeconds = STORM_SECONDS,
                stormSolved = 0,
                stormActive = true,
            )
        }
        startRun(PuzzleRunMode.STORM, null)
        stormJob = viewModelScope.launch {
            while (_state.value.stormActive && _state.value.stormRemainingSeconds > 0) {
                delay(1_000)
                _state.update { it.copy(stormRemainingSeconds = (it.stormRemainingSeconds - 1).coerceAtLeast(0)) }
            }
            if (_state.value.stormActive) {
                finishStorm()
            }
        }
    }

    fun startTheme(theme: String) = startRun(PuzzleRunMode.THEME, theme)

    fun loadNext() {
        when (_state.value.runMode) {
            PuzzleRunMode.STORM -> loadPuzzle(random = true)
            PuzzleRunMode.STREAK -> loadPuzzle(random = true)
            PuzzleRunMode.THEME -> loadPuzzle(random = true)
            PuzzleRunMode.DAILY -> loadPuzzle(random = true)
            PuzzleRunMode.HEALTHY_MIX -> loadPuzzle(random = true)
        }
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
            it.copy(hintSquare = from, message = "Look at the piece on $from.")
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun startRun(runMode: PuzzleRunMode, theme: String?) {
        loadJob?.cancel()
        moveJob?.cancel()
        _state.update {
            it.copy(
                screenMode = PuzzleScreenMode.SOLVER,
                runMode = runMode,
                selectedTheme = theme,
                menuMessage = null,
                errorMessage = null,
            )
        }
        if (runMode == PuzzleRunMode.STORM && !_state.value.stormActive) {
            _state.update { it.copy(stormRemainingSeconds = STORM_SECONDS, stormSolved = 0, stormActive = true) }
            stormJob?.cancel()
            stormJob = viewModelScope.launch {
                while (_state.value.stormActive && _state.value.stormRemainingSeconds > 0) {
                    delay(1_000)
                    _state.update { it.copy(stormRemainingSeconds = (it.stormRemainingSeconds - 1).coerceAtLeast(0)) }
                }
                if (_state.value.stormActive) finishStorm()
            }
        }
        loadPuzzle(random = false)
    }

    private fun loadPuzzle(random: Boolean) {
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
            val current = _state.value
            val puzzle = if (!random && current.runMode == PuzzleRunMode.DAILY) {
                current.dailyPuzzle ?: selectPuzzle(current, random = false)
            } else {
                selectPuzzle(current, random)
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
                    message = when (current.runMode) {
                        PuzzleRunMode.STREAK -> "Streak ${it.streak}. Find the best move."
                        PuzzleRunMode.STORM -> "Storm: ${it.stormRemainingSeconds}s left. Find the best move."
                        else -> "Find the best move for ${sideToMove(position)}."
                    },
                )
            }
        }
    }

    private suspend fun selectPuzzle(current: PuzzleUiState, random: Boolean): PuzzleEntry? = when (current.runMode) {
        PuzzleRunMode.DAILY -> if (random) catalog.getRandomPuzzle().getOrNull() else current.dailyPuzzle
            ?: catalog.getRandomPuzzle().getOrNull()
        PuzzleRunMode.HEALTHY_MIX -> catalog.getRandomPuzzle().getOrNull()
        PuzzleRunMode.THEME -> catalog.getRandomPuzzle(theme = current.selectedTheme).getOrNull()
        PuzzleRunMode.STREAK -> {
            val minRating = 600 + current.streak * 100
            catalog.getRandomPuzzle(minRating = minRating, maxRating = minRating + 400).getOrNull()
                ?: catalog.getRandomPuzzle().getOrNull()
        }
        PuzzleRunMode.STORM -> catalog.getRandomPuzzle().getOrNull()
    }

    private fun selectIfOwnPiece(square: String) {
        val position = _state.value.position ?: return
        val piece = BoardGeometry.pieceAt(position.pieces, square)
        if (piece != null && piece.side == position.turn) {
            val destinations = BoardGeometry.destinationSquares(square, position.legalMoves)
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
                progressStore.recordMissed(puzzle.puzzleId, _state.value.selectedTheme ?: puzzle.themes.firstOrNull())
            }
            val storm = _state.value.runMode == PuzzleRunMode.STORM
            val streak = _state.value.runMode == PuzzleRunMode.STREAK
            _state.update {
                it.copy(
                    pendingPromotion = null,
                    selectedSquare = null,
                    legalDestinations = emptySet(),
                    message = when {
                        storm -> "Missed. Loading the next storm puzzle…"
                        streak -> "Streak ended. That was not the move."
                        else -> "That is not the move. Try again."
                    },
                    status = if (streak) PuzzleStatus.FAILED else it.status,
                )
            }
            if (storm) {
                viewModelScope.launch {
                    delay(650)
                    if (_state.value.stormActive) loadPuzzle(random = true)
                }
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
        val current = _state.value
        val puzzle = current.puzzle
        val storm = current.runMode == PuzzleRunMode.STORM
        val nextStormScore = if (storm) current.stormSolved + 1 else null
        progressStore.recordSolved(
            puzzleId = puzzle?.puzzleId,
            theme = current.selectedTheme ?: puzzle?.themes?.firstOrNull(),
            stormScore = nextStormScore,
        )
        _state.update {
            it.copy(
                position = position,
                lastMoveSquares = lastMove,
                status = PuzzleStatus.SOLVED,
                stormSolved = nextStormScore ?: it.stormSolved,
                message = if (storm) "Solved! Storm score ${nextStormScore}." else "Solved! Nice work.",
            )
        }
        if (storm) {
            viewModelScope.launch {
                delay(500)
                if (_state.value.stormActive) loadPuzzle(random = true)
            }
        }
    }

    private fun finishStorm() {
        stormJob?.cancel()
        val solved = _state.value.stormSolved
        _state.update {
            it.copy(
                stormActive = false,
                screenMode = PuzzleScreenMode.MENU,
                menuMessage = "Storm finished — $solved solved.",
                status = PuzzleStatus.LOADING,
            )
        }
    }

    private suspend fun inspect(puzzle: PuzzleEntry): ChessPositionSnapshot? =
        chessCore.inspectPosition(puzzle.fen).getOrNull()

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

    private fun sideToMove(position: ChessPositionSnapshot): String =
        if (position.turn == ChessSide.WHITE) "White" else "Black"

    private companion object {
        const val STORM_SECONDS = 180
    }
}

internal fun groupPuzzleThemes(themes: List<String>): List<PuzzleThemeGroup> {
    val groups = linkedMapOf(
        "Opening" to mutableListOf<String>(),
        "Middlegame" to mutableListOf(),
        "Endgames" to mutableListOf(),
        "Checkmate patterns" to mutableListOf(),
        "Tactics" to mutableListOf(),
        "Special moves" to mutableListOf(),
        "Puzzle length" to mutableListOf(),
        "Difficulty" to mutableListOf(),
        "Other" to mutableListOf(),
    )
    themes.forEach { theme ->
        val group = when {
            theme == "opening" -> "Opening"
            theme in MIDDLEGAME_THEMES -> "Middlegame"
            theme in ENDGAME_THEMES -> "Endgames"
            theme == "mate" || theme.startsWith("mateIn") || theme.endsWith("Mate") -> "Checkmate patterns"
            theme in TACTIC_THEMES -> "Tactics"
            theme in SPECIAL_THEMES -> "Special moves"
            theme in LENGTH_THEMES -> "Puzzle length"
            theme in DIFFICULTY_THEMES -> "Difficulty"
            else -> "Other"
        }
        groups.getValue(group) += theme
    }
    return groups.mapNotNull { (title, values) ->
        values.takeIf { it.isNotEmpty() }?.let { PuzzleThemeGroup(title, it) }
    }
}

private val MIDDLEGAME_THEMES = setOf(
    "middlegame", "kingsideAttack", "queensideAttack", "attackingF2F7",
    "exposedKing", "hangingPiece", "defensiveMove", "advantage", "crushing",
)

private val ENDGAME_THEMES = setOf(
    "endgame", "pawnEndgame", "bishopEndgame", "knightEndgame", "queenEndgame",
    "queenRookEndgame", "rookEndgame",
)

private val TACTIC_THEMES = setOf(
    "fork", "pin", "skewer", "discoveredAttack", "discoveredCheck", "doubleCheck",
    "deflection", "clearance", "attraction", "interference", "intermezzo",
    "sacrifice", "zugzwang", "xRayAttack", "capturingDefender", "collinearMove",
    "quietMove", "trappedPiece", "advancedPawn",
)

private val SPECIAL_THEMES = setOf(
    "castling", "enPassant", "promotion", "underPromotion",
)

private val LENGTH_THEMES = setOf("oneMove", "short", "long", "veryLong")

private val DIFFICULTY_THEMES = setOf("master", "masterVsMaster", "superGM")
