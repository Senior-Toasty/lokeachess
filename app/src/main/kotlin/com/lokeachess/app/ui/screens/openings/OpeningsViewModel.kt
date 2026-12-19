package com.lokeachess.app.ui.screens.openings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningEntry
import com.lokeachess.core.chess.catalog.OpeningRecognizer
import com.lokeachess.core.chess.catalog.RecognizedOpening
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** The name of the position itself, which a transposed line shares with its other orders. */
    val recognizedOpening: RecognizedOpening? = null,
    val continuations: List<OpeningContinuation> = emptyList(),
    val flipped: Boolean = false,
    val previewUci: String? = null,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val errorMessage: String? = null,
) {
    val openingName: String
        get() = recognizedOpening?.name ?: localOpening?.name ?: "Starting position"
    val openingEco: String? get() = recognizedOpening?.eco ?: localOpening?.eco
}

class OpeningsViewModel(
    private val catalog: OpeningCatalog,
    private val chessCore: ChessCoreGateway,
    private val openingRecognizer: OpeningRecognizer,
) : ViewModel() {

    private val _state = MutableStateFlow(OpeningsUiState())
    val state: StateFlow<OpeningsUiState> = _state.asStateFlow()
    private var lineJob: Job? = null
    private val history = ArrayDeque<List<String>>()
    private val future = ArrayDeque<List<String>>()
    private val invalidLines = mutableSetOf<String>()

    init {
        loadLine(emptyList(), recordHistory = false)
        viewModelScope.launch {
            validateBundledLines()
        }
    }

    fun retry() = loadLine(_state.value.lineUci, recordHistory = false)

    private suspend fun validateBundledLines() = withContext(Dispatchers.IO) {
        val entries = catalog.allOpenings().getOrElse { error ->
            Log.w(TAG, "Could not read the bundled opening book", error)
            return@withContext
        }
        var invalid = 0
        entries.forEach { entry ->
            val replay = chessCore.replayGameLine(initialFen = null, movesUci = entry.uciMoves)
            if (replay.isFailure) {
                invalid++
                invalidLines += entry.uciMoves.joinToString(" ")
                Log.w(TAG, "Skipping invalid opening line ${entry.eco} ${entry.name}: ${entry.uciMoves.joinToString(" ")}")
            }
        }
        Log.i(TAG, "Validated ${entries.size} opening lines; skipped $invalid invalid rows")
    }

    fun selectContinuation(continuation: OpeningContinuation) {
        val next = _state.value.lineUci + continuation.uci
        if (next.joinToString(" ") in invalidLines) {
            _state.update { it.copy(errorMessage = "That opening line is unavailable in the bundled book.") }
            return
        }
        loadLine(next)
    }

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
                Log.w(TAG, "Opening line failed: ${line.joinToString(" ")}", replay.exceptionOrNull())
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "That opening line could not be shown. Try another line or reset the board.",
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
            val recognized = if (line.isEmpty()) {
                null
            } else {
                openingRecognizer.recognize(
                    fens = buildList {
                        add(game.initialFen)
                        game.appliedMoves.forEach { add(it.fenAfter) }
                    },
                    variant = ChessVariant.STANDARD,
                ).getOrNull()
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
                    recognizedOpening = recognized,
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
        val candidates: List<Pair<String, OpeningEntry>> = if (lineUci.isEmpty()) {
            FIRST_MOVES.mapNotNull { next ->
                catalog.findByUciPrefix(listOf(next), limit = 1)
                    .getOrNull()
                    ?.firstOrNull()
                    ?.let { next to it }
            }
        } else {
            // One query covers every continuation: each candidate's opening is the entry
            // whose move list is exactly one ply longer than the current line.
            catalog.findByUciPrefix(lineUci, limit = 200)
                .getOrDefault(emptyList())
                .filter { it.uciMoves.size == lineUci.size + 1 }
                .groupBy { it.uciMoves.last() }
                .map { (move, entries) -> move to entries.first() }
        }
        val results = mutableListOf<OpeningContinuation>()
        val whiteToMove = position.turn == ChessSide.WHITE
        for ((next, opening) in candidates) {
            // Only the last ply is unknown, so apply it to the position on screen instead of
            // replaying the whole line through the Rust core.
            val applied = chessCore.applyUciMove(position.fen, next).getOrNull() ?: continue
            results += OpeningContinuation(
                uci = next,
                san = applied.san,
                label = formatSanLine(listOf(applied.san), position.fullmoveNumber, whiteToMove),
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

    private companion object {
        const val TAG = "OpeningsViewModel"
        val FIRST_MOVES = listOf("e2e4", "d2d4", "g1f3", "c2c4")
    }
}
