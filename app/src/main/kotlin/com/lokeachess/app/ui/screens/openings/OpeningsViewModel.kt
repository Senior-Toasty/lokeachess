package com.lokeachess.app.ui.screens.openings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.app.ui.components.uciSquares
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningEntry
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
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
    val currentOpening: OpeningEntry? = null,
    val continuations: List<OpeningContinuation> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<OpeningEntry> = emptyList(),
    val isSearching: Boolean = false,
    val errorMessage: String? = null,
)

class OpeningsViewModel(
    private val catalog: OpeningCatalog,
    private val chessCore: ChessCoreGateway,
    private val engine: ChessGameEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(OpeningsUiState())
    val state: StateFlow<OpeningsUiState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var lineJob: Job? = null

    init {
        viewModelScope.launch {
            val active = engine.activeGame.value ?: engine.restoreLatestOngoingGame().getOrNull()
            val line = active?.moves?.take(active.currentPly)?.map { it.uci }.orEmpty()
            loadLine(line)
        }
    }

    fun selectContinuation(continuation: OpeningContinuation) {
        loadLine(_state.value.lineUci + continuation.uci)
    }

    fun selectOpening(entry: OpeningEntry) {
        _state.update { it.copy(searchQuery = "", searchResults = emptyList()) }
        loadLine(entry.uciMoves)
    }

    fun back() {
        val line = _state.value.lineUci
        if (line.isEmpty()) return
        loadLine(line.dropLast(1))
    }

    fun resetLine() {
        loadLine(emptyList())
    }

    fun updateSearch(query: String) {
        _state.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            searchJob?.cancel()
            _state.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(isSearching = true) }
            val results = catalog.searchOpenings(query, limit = 25).getOrDefault(emptyList())
            if (_state.value.searchQuery == query) {
                _state.update { it.copy(isSearching = false, searchResults = results) }
            }
        }
    }

    private fun loadLine(lineUci: List<String>) {
        lineJob?.cancel()
        lineJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val replay = chessCore.replayGameLine(initialFen = null, movesUci = lineUci)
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
            val sanMoves = game.appliedMoves.map { it.san }
            val position = game.currentPosition
            val lineSan = formatSanLine(
                sanMoves = sanMoves,
                startingFullMove = 1,
                whiteToMove = true,
            )
            val current = if (lineUci.isEmpty()) {
                null
            } else {
                catalog.findByUciPrefix(lineUci, limit = 1).getOrNull()?.firstOrNull()
            }
            val continuations = buildContinuations(lineUci, position)
            _state.update {
                it.copy(
                    isLoading = false,
                    position = position,
                    lineUci = lineUci,
                    lineSan = lineSan,
                    currentOpening = current,
                    continuations = continuations,
                    errorMessage = null,
                )
            }
        }
    }

    private suspend fun buildContinuations(
        lineUci: List<String>,
        position: ChessPositionSnapshot,
    ): List<OpeningContinuation> {
        if (lineUci.isEmpty()) {
            val candidates = listOf("e2e4", "d2d4", "g1f3", "c2c4")
            return candidates.mapNotNull { uci ->
                val entry = catalog.findByUciPrefix(listOf(uci), limit = 1).getOrNull()?.firstOrNull()
                    ?: return@mapNotNull null
                val replay = chessCore.replayGameLine(initialFen = null, movesUci = listOf(uci)).getOrNull()
                val san = replay?.appliedMoves?.lastOrNull()?.san ?: return@mapNotNull null
                OpeningContinuation(
                    uci = uci,
                    san = san,
                    label = formatSanLine(listOf(san), 1, whiteToMove = true),
                    openingName = entry.name,
                    eco = entry.eco,
                )
            }
        }

        val entries = catalog.findByUciPrefix(lineUci, limit = 80).getOrDefault(emptyList())
        val seen = mutableSetOf<String>()
        val results = mutableListOf<OpeningContinuation>()
        for (entry in entries) {
            if (entry.uciMoves.size <= lineUci.size) continue
            val next = entry.uciMoves[lineUci.size]
            if (!seen.add(next)) continue
            val replay = chessCore.replayGameLine(
                initialFen = null,
                movesUci = lineUci + next,
            ).getOrNull() ?: continue
            val san = replay.appliedMoves.lastOrNull()?.san ?: continue
            val fullMove = position.fullmoveNumber
            val whiteToMove = position.turn == com.lokeachess.core.rust.ChessSide.WHITE
            results += OpeningContinuation(
                uci = next,
                san = san,
                label = formatSanLine(listOf(san), fullMove, whiteToMove),
                openingName = entry.name,
                eco = entry.eco,
            )
            if (results.size >= 6) break
        }
        return results
    }
}
