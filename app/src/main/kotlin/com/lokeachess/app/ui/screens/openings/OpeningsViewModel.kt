package com.lokeachess.app.ui.screens.openings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningEntry
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OpeningContinuation(
    val uci: String,
    val san: String,
    val label: String,
    val openingName: String,
    val eco: String,
)

data class OpeningsUiState(
    val isLoading: Boolean = true,
    val position: ChessPositionSnapshot? = null,
    val lineUci: List<String> = emptyList(),
    val lineSan: String = "",
    val localOpening: OpeningEntry? = null,
    val continuations: List<OpeningContinuation> = emptyList(),
    val flipped: Boolean = false,
    val previewUci: String? = null,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val errorMessage: String? = null,
) {
    val openingName: String get() = localOpening?.name ?: "Starting position"
    val openingEco: String? get() = localOpening?.eco
}

class OpeningsViewModel(
    private val catalog: OpeningCatalog,
    private val chessCore: ChessCoreGateway,
    engine: ChessGameEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(OpeningsUiState())
    val state: StateFlow<OpeningsUiState> = _state.asStateFlow()
    private var lineJob: Job? = null
    private val history = ArrayDeque<List<String>>()
    private val future = ArrayDeque<List<String>>()

    init {
        viewModelScope.launch {
            val active = engine.activeGame.value ?: engine.restoreLatestOngoingGame().getOrNull()
            val line = active?.moves?.take(active.currentPly)?.map { it.uci }.orEmpty()
            loadLine(line, recordHistory = false)
        }
    }

    fun selectContinuation(continuation: OpeningContinuation) =
        loadLine(_state.value.lineUci + continuation.uci)

    fun back() {
        val previous = history.removeLastOrNull() ?: return
        future.addFirst(_state.value.lineUci)
        loadLine(previous, recordHistory = false)
    }

    fun forward() {
        val next = future.removeFirstOrNull() ?: return
        history.addLast(_state.value.lineUci)
        loadLine(next, recordHistory = false)
    }

    fun resetLine() = loadLine(emptyList())

    fun toggleFlip() {
        _state.update { it.copy(flipped = !it.flipped) }
    }

    fun previewMove(uci: String?) {
        _state.update { it.copy(previewUci = uci) }
    }

    private fun loadLine(line: List<String>, recordHistory: Boolean = true) {
        lineJob?.cancel()
        lineJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val replay = chessCore.replayGameLine(initialFen = null, movesUci = line)
            if (replay.isFailure) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = replay.exceptionOrNull()?.message ?: "Could not replay that line",
                    )
                }
                return@launch
            }
            val game = replay.getOrThrow()
            val position = game.currentPosition
            val lineSan = formatSanLine(
                sanMoves = game.appliedMoves.map { it.san },
                startingFullMove = 1,
                whiteToMove = true,
            )
            val opening = if (line.isEmpty()) {
                null
            } else {
                catalog.findByUciPrefix(line, limit = 25).getOrNull()
                    ?.firstOrNull { it.uciMoves.size == line.size }
                    ?: catalog.findByUciPrefix(line, limit = 1).getOrNull()?.firstOrNull()
            }
            if (recordHistory && line != _state.value.lineUci) {
                history.addLast(_state.value.lineUci)
                future.clear()
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    position = position,
                    lineUci = line,
                    lineSan = lineSan,
                    localOpening = opening,
                    continuations = buildContinuations(line, position),
                    canGoBack = history.isNotEmpty(),
                    canGoForward = future.isNotEmpty(),
                    errorMessage = null,
                )
            }
        }
    }

    private suspend fun buildContinuations(
        lineUci: List<String>,
        position: ChessPositionSnapshot,
    ): List<OpeningContinuation> {
        val candidates = if (lineUci.isEmpty()) {
            listOf("e2e4", "d2d4", "g1f3", "c2c4")
        } else {
            catalog.findByUciPrefix(lineUci, limit = 200)
                .getOrDefault(emptyList())
                .mapNotNull { it.uciMoves.getOrNull(lineUci.size) }
                .distinct()
        }
        val seen = mutableSetOf<String>()
        val results = mutableListOf<OpeningContinuation>()
        for (next in candidates) {
            if (!seen.add(next)) continue
            val entries = catalog.findByUciPrefix(lineUci + next, limit = 1)
                .getOrNull()
                .orEmpty()
            val opening = entries.firstOrNull() ?: continue
            val replay = chessCore.replayGameLine(initialFen = null, movesUci = lineUci + next)
                .getOrNull() ?: continue
            val san = replay.appliedMoves.lastOrNull()?.san ?: continue
            val whiteToMove = position.turn == ChessSide.WHITE
            results += OpeningContinuation(
                uci = next,
                san = san,
                label = formatSanLine(listOf(san), position.fullmoveNumber, whiteToMove),
                openingName = opening.name,
                eco = opening.eco,
            )
            if (results.size >= 8) break
        }
        return results
    }

    override fun onCleared() {
        lineJob?.cancel()
        super.onCleared()
    }
}
