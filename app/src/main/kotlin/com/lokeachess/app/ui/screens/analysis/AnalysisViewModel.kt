package com.lokeachess.app.ui.screens.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.app.ui.components.formatEvaluation
import com.lokeachess.app.ui.components.whiteEvaluationFraction
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.EngineConfiguration
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.StockfishEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AnalysisUiState(
    val isLoading: Boolean = true,
    val game: ChessGameState? = null,
    val viewingPly: Int = 0,
    val position: ChessPositionSnapshot? = null,
    val lastMoveSquares: Set<String> = emptySet(),
    val evaluationText: String = "0.0",
    val whiteFraction: Float = 0.5f,
    val principalVariation: String = "",
    val depth: Int? = null,
    val isAnalyzing: Boolean = false,
    val engineMessage: String? = null,
    val errorMessage: String? = null,
    val openingName: String? = null,
) {
    val moveCount: Int get() = game?.currentPly ?: 0

    val sanMoves: List<String>
        get() = game?.moves?.take(game.currentPly)?.map { it.san }.orEmpty()
}

class AnalysisViewModel(
    private val engine: ChessGameEngine,
    private val chessCore: ChessCoreGateway,
    private val stockfishEngine: StockfishEngine,
    private val openingCatalog: OpeningCatalog,
) : ViewModel() {

    private val _state = MutableStateFlow(AnalysisUiState())
    val state: StateFlow<AnalysisUiState> = _state.asStateFlow()

    private var analysisJob: Job? = null
    private var viewJob: Job? = null
    private var engineInitialized = false
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun load() {
        viewJob?.cancel()
        analysisJob?.cancel()
        viewJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val game = engine.activeGame.value
                ?: engine.restoreLatestOngoingGame().getOrNull()
                ?: engine.observeSavedGames().firstOrNull()?.firstOrNull()?.let { summary ->
                    engine.loadGame(summary.gameId).getOrNull()
                }
            if (game == null) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        game = null,
                        position = null,
                        errorMessage = "No game to analyse yet. Play a game first, then come back.",
                    )
                }
                return@launch
            }
            _state.update { it.copy(isLoading = false, game = game) }
            viewPly(game.currentPly)
        }
    }

    fun viewPly(ply: Int) {
        val game = _state.value.game ?: return
        val clamped = ply.coerceIn(0, game.currentPly)
        viewJob?.cancel()
        viewJob = viewModelScope.launch {
            val fen = if (clamped == 0) {
                game.initialFen
            } else {
                game.moves[clamped - 1].fenAfter
            }
            chessCore.inspectPosition(fen).onSuccess { position ->
                val lastMove = if (clamped > 0) {
                    val uci = game.moves[clamped - 1].uci
                    if (uci.length >= 4) setOf(uci.substring(0, 2), uci.substring(2, 4)) else emptySet()
                } else {
                    emptySet()
                }
                val lineUci = game.moves.take(clamped).map { it.uci }
                val openingName = if (lineUci.isEmpty()) {
                    null
                } else {
                    openingCatalog.findByUciPrefix(lineUci, limit = 1)
                        .getOrNull()
                        ?.firstOrNull()
                        ?.let { "${it.name} (${it.eco})" }
                }
                _state.update {
                    it.copy(
                        viewingPly = clamped,
                        position = position,
                        lastMoveSquares = lastMove,
                        evaluationText = "0.0",
                        whiteFraction = 0.5f,
                        principalVariation = "",
                        depth = null,
                        isAnalyzing = true,
                        engineMessage = null,
                        openingName = openingName,
                    )
                }
                analyze(position)
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        isAnalyzing = false,
                        errorMessage = error.message ?: "Could not load that position",
                    )
                }
            }
        }
    }

    fun stopEngine() {
        viewJob?.cancel()
        analysisJob?.cancel()
        viewModelScope.launch { stockfishEngine.cancelSearch() }
    }

    private fun analyze(position: ChessPositionSnapshot) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            stockfishEngine.cancelSearch()
            engine.cancelComputerSearch()
            if (!engineInitialized) {
                stockfishEngine.initialize(EngineConfiguration.ANALYSIS_DEFAULT).onFailure { error ->
                    _state.update {
                        it.copy(
                            isAnalyzing = false,
                            engineMessage = "Stockfish unavailable: ${error.message ?: "not installed"}",
                        )
                    }
                    return@launch
                }
                engineInitialized = true
            }
            stockfishEngine.analyzePosition(
                fen = position.fen,
                limits = EngineSearchLimits(depth = 12, multiPv = 2),
            ).onSuccess { result ->
                val primary = result.primaryVariation
                val sideToMoveIsWhite = position.turn == ChessSide.WHITE
                val evaluation = primary?.let { formatEvaluation(it.score, sideToMoveIsWhite) } ?: "0.0"
                val fraction = primary?.let { whiteEvaluationFraction(it.score, sideToMoveIsWhite) } ?: 0.5f
                val pvSan = primary?.pvMovesUci?.take(8)?.let { pv ->
                    chessCore.replayGameLine(position.fen, pv).getOrNull()
                        ?.appliedMoves
                        ?.map { it.san }
                }.orEmpty()
                _state.update {
                    it.copy(
                        isAnalyzing = false,
                        evaluationText = evaluation,
                        whiteFraction = fraction,
                        principalVariation = formatSanLine(
                            sanMoves = pvSan,
                            startingFullMove = position.fullmoveNumber,
                            whiteToMove = sideToMoveIsWhite,
                        ),
                        depth = primary?.depth,
                        engineMessage = null,
                    )
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        isAnalyzing = false,
                        engineMessage = "Stockfish unavailable: ${error.message ?: "search failed"}",
                    )
                }
            }
        }
    }

    override fun onCleared() {
        analysisJob?.cancel()
        cleanupScope.launch { stockfishEngine.cancelSearch() }
        super.onCleared()
    }
}
