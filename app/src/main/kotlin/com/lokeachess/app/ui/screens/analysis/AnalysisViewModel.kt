package com.lokeachess.app.ui.screens.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.BoardArrow
import com.lokeachess.app.ui.components.LichessShapeColors
import com.lokeachess.app.ui.components.formatEvaluation
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.app.ui.components.whiteEvaluationFraction
import com.lokeachess.core.chess.analysis.EngineVariationEvaluation
import com.lokeachess.core.chess.analysis.MoveClassification
import com.lokeachess.core.chess.analysis.PositionEvaluation
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.EngineConfiguration
import com.lokeachess.core.stockfish.EngineScore
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.StockfishEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReviewSummary(
    val white: Map<MoveClassification, Int> = emptyMap(),
    val black: Map<MoveClassification, Int> = emptyMap(),
    val whiteAverageDrop: Double? = null,
    val blackAverageDrop: Double? = null,
) {
    fun count(side: ChessSide, classification: MoveClassification): Int =
        (if (side == ChessSide.WHITE) white else black)[classification] ?: 0

    val total: Int get() = white.values.sum() + black.values.sum()
}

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
    val analyses: List<MoveAnalysis> = emptyList(),
    val isReviewing: Boolean = false,
    val reviewCompleted: Int = 0,
    val reviewTotal: Int = 0,
    val reviewMessage: String? = null,
    val arrows: List<BoardArrow> = emptyList(),
    val showEvaluation: Boolean = true,
    val flipped: Boolean = false,
    val reviewSummary: ReviewSummary = ReviewSummary(),
) {
    val moveCount: Int get() = game?.currentPly ?: 0

    val sanMoves: List<String>
        get() = game?.moves?.take(game.currentPly)?.map { it.san }.orEmpty()

    val classifications: List<MoveClassification?>
        get() = analyses.map { it.classification }

    fun analysisAtPly(ply: Int): MoveAnalysis? = analyses.firstOrNull { it.ply == ply }

    val reviewProgress: Float
        get() = if (reviewTotal <= 0) 0f else (reviewCompleted.toFloat() / reviewTotal).coerceIn(0f, 1f)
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
    private val cleanupScope = kotlinx.coroutines.CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun load(force: Boolean = false) {
        val current = _state.value
        if (!force && current.game != null && (current.reviewCompleted > 0 || current.isReviewing)) {
            val active = engine.activeGame.value
            if (active == null || (active.gameId == current.game.gameId && active.currentPly == current.game.currentPly)) {
                return
            }
        }
        viewJob?.cancel()
        analysisJob?.cancel()
        viewJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null, isReviewing = false) }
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
            startReview()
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
                        openingName = openingName,
                    )
                }
                applyCurrentAnalysis()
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

    fun startReview() {
        val game = _state.value.game ?: return
        if (game.currentPly == 0) {
            _state.update { it.copy(isReviewing = false, reviewMessage = "No moves to review.") }
            return
        }
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isReviewing = true,
                    reviewCompleted = 0,
                    reviewTotal = game.currentPly + 1,
                    reviewMessage = "Analyzing game…",
                    errorMessage = null,
                )
            }
            try {
                if (!engineInitialized) {
                    stockfishEngine.initialize(EngineConfiguration.ANALYSIS_DEFAULT).onFailure { error ->
                        _state.update {
                            it.copy(
                                isReviewing = false,
                                isAnalyzing = false,
                                engineMessage = "Stockfish unavailable: ${error.message ?: "not installed"}",
                            )
                        }
                        return@launch
                    }
                    engineInitialized = true
                }
                val analyzer = GameAnalyzer(
                    stockfishEngine = stockfishEngine,
                    chessCore = chessCore,
                    openingCatalog = openingCatalog,
                )
                val results = analyzer.analyze(
                    game = game,
                    depth = ANALYSIS_DEPTH,
                    multiPv = ANALYSIS_MULTI_PV,
                    onProgress = { completed, total ->
                        _state.update { it.copy(reviewCompleted = completed, reviewTotal = total) }
                    },
                )
                _state.update {
                    it.copy(
                        analyses = results,
                        isReviewing = false,
                        reviewMessage = null,
                        reviewSummary = summarize(results),
                    )
                }
                applyCurrentAnalysis()
            } catch (cancelled: CancellationException) {
                _state.update {
                    it.copy(
                        isReviewing = false,
                        isAnalyzing = false,
                        reviewMessage = "Analysis cancelled.",
                    )
                }
                throw cancelled
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isReviewing = false,
                        isAnalyzing = false,
                        engineMessage = "Stockfish unavailable: ${t.message ?: "search failed"}",
                    )
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) {
                    stockfishEngine.cancelSearch()
                }
            }
        }
    }

    fun analyzeCurrentPosition() {
        val current = _state.value
        val position = current.position ?: return
        if (current.isReviewing) return
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _state.update { it.copy(isAnalyzing = true, engineMessage = null, errorMessage = null) }
            try {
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
                val result = stockfishEngine.analyzePosition(
                    fen = position.fen,
                    limits = EngineSearchLimits(depth = 18, multiPv = 3),
                ).getOrElse { error ->
                    _state.update {
                        it.copy(
                            isAnalyzing = false,
                            engineMessage = "Stockfish unavailable: ${error.message ?: "search failed"}",
                        )
                    }
                    return@launch
                }
                val variations = result.variations
                    .sortedBy { it.multiPvIndex }
                    .mapNotNull { variation ->
                        val move = variation.pvMovesUci.firstOrNull()?.takeIf { it.length >= 4 }
                            ?: return@mapNotNull null
                        EngineVariationEvaluation(
                            moveUci = move,
                            score = variation.score,
                            depth = variation.depth,
                            pvMovesUci = variation.pvMovesUci,
                        )
                    }
                val primary = result.primaryVariation
                val evaluation = PositionEvaluation(
                    score = primary?.score ?: EngineScore.Centipawns(0),
                    bestMoveUci = result.bestMoveUci.takeUnless { it.isBlank() || it == "(none)" },
                    variations = variations,
                    depth = primary?.depth,
                )
                val sideToMoveIsWhite = position.turn == ChessSide.WHITE
                val pvSan = variations.firstOrNull()?.pvMovesUci?.take(8)?.let { pv ->
                    chessCore.replayGameLine(position.fen, pv).getOrNull()
                        ?.appliedMoves
                        ?.map { it.san }
                }.orEmpty()
                _state.update {
                    it.copy(
                        evaluationText = formatEvaluation(evaluation.score, sideToMoveIsWhite),
                        whiteFraction = whiteEvaluationFraction(evaluation.score, sideToMoveIsWhite),
                        principalVariation = formatSanLine(
                            sanMoves = pvSan,
                            startingFullMove = position.fullmoveNumber,
                            whiteToMove = sideToMoveIsWhite,
                        ),
                        depth = evaluation.depth,
                        arrows = arrowsFor(evaluation),
                        isAnalyzing = false,
                        engineMessage = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isAnalyzing = false) }
                throw cancelled
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isAnalyzing = false,
                        engineMessage = "Stockfish unavailable: ${t.message ?: "search failed"}",
                    )
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) {
                    stockfishEngine.cancelSearch()
                }
            }
        }
    }

    fun cancelReview() {
        analysisJob?.cancel()
        analysisJob = null
        _state.update {
            it.copy(
                isReviewing = false,
                isAnalyzing = false,
                reviewMessage = "Analysis cancelled.",
            )
        }
        viewModelScope.launch { stockfishEngine.cancelSearch() }
    }

    fun toggleEvaluation() {
        _state.update { it.copy(showEvaluation = !it.showEvaluation) }
    }

    fun toggleFlip() {
        _state.update { it.copy(flipped = !it.flipped) }
    }

    fun stopEngine() {
        viewJob?.cancel()
        analysisJob?.cancel()
        cleanupScope.launch { stockfishEngine.cancelSearch() }
    }

    private suspend fun applyCurrentAnalysis() {
        val current = _state.value
        val ply = current.viewingPly
        val position = current.position ?: return
        val analysis = current.analysisAtPly(ply)
        val evaluation = if (ply == 0) {
            current.analyses.firstOrNull()?.before
        } else {
            analysis?.after
        }
        val sideToMoveIsWhite = position.turn == ChessSide.WHITE
        val evaluationText = evaluation?.score?.let { formatEvaluation(it, sideToMoveIsWhite) } ?: "0.0"
        val fraction = evaluation?.score?.let { whiteEvaluationFraction(it, sideToMoveIsWhite) } ?: 0.5f
        val principal = evaluation?.variations?.firstOrNull()
        val pvSan = principal?.pvMovesUci?.take(8)?.let { pv ->
            chessCore.replayGameLine(position.fen, pv).getOrNull()
                ?.appliedMoves
                ?.map { it.san }
        }.orEmpty()
        val arrows = arrowsFor(evaluation)
        _state.update {
            it.copy(
                evaluationText = evaluationText,
                whiteFraction = fraction,
                principalVariation = formatSanLine(
                    sanMoves = pvSan,
                    startingFullMove = position.fullmoveNumber,
                    whiteToMove = sideToMoveIsWhite,
                ),
                depth = evaluation?.depth,
                isAnalyzing = current.isReviewing && analysis == null && ply != 0,
                engineMessage = null,
                arrows = arrows,
            )
        }
    }

    private fun arrowsFor(evaluation: PositionEvaluation?): List<BoardArrow> {
        val variations = evaluation?.variations.orEmpty().filter { it.moveUci.length >= 4 }
        return variations.mapIndexed { index, variation ->
            val primary = index == 0
            BoardArrow(
                from = variation.moveUci.take(2),
                to = variation.moveUci.substring(2, 4),
                color = LichessShapeColors.Blue,
                scale = if (primary) 1f else 0.72f,
                alpha = if (primary) 0.67f else (0.48f - index * 0.08f).coerceAtLeast(0.18f),
            )
        }
    }

    private fun summarize(analyses: List<MoveAnalysis>): ReviewSummary {
        val whiteCounts = mutableMapOf<MoveClassification, Int>()
        val blackCounts = mutableMapOf<MoveClassification, Int>()
        val whiteDrops = mutableListOf<Double>()
        val blackDrops = mutableListOf<Double>()
        analyses.forEach { analysis ->
            val classification = analysis.classification ?: return@forEach
            if (analysis.move.movedSide == ChessSide.WHITE) {
                whiteCounts[classification] = (whiteCounts[classification] ?: 0) + 1
                analysis.winProbabilityDrop?.let { whiteDrops += it }
            } else {
                blackCounts[classification] = (blackCounts[classification] ?: 0) + 1
                analysis.winProbabilityDrop?.let { blackDrops += it }
            }
        }
        return ReviewSummary(
            white = whiteCounts,
            black = blackCounts,
            whiteAverageDrop = whiteDrops.takeIf { it.isNotEmpty() }?.average(),
            blackAverageDrop = blackDrops.takeIf { it.isNotEmpty() }?.average(),
        )
    }

    override fun onCleared() {
        analysisJob?.cancel()
        cleanupScope.launch { stockfishEngine.cancelSearch() }
        super.onCleared()
    }

    private companion object {
        const val ANALYSIS_DEPTH = 12
        const val ANALYSIS_MULTI_PV = 3
    }
}
