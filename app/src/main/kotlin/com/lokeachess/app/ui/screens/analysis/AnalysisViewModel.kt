package com.lokeachess.app.ui.screens.analysis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.BoardArrow
import com.lokeachess.app.ui.components.LichessShapeColors
import com.lokeachess.app.ui.components.PendingPromotion
import com.lokeachess.app.ui.components.formatEvaluation
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.app.ui.components.whiteEvaluationFraction
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningRecognizer
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessDrawReason
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.PgnHeaderModel
import com.lokeachess.core.stockfish.EngineConfiguration
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.StockfishEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AnalysisNode(
    val id: Long,
    val parentId: Long?,
    val uci: String?,
    val san: String?,
    val fen: String,
    val ply: Int,
    val depth: Int,
    val snapshot: ChessPositionSnapshot,
)

data class AnalysisOpeningContinuation(
    val uci: String,
    val san: String,
    val label: String,
    val openingName: String,
    val eco: String,
)

data class AnalysisUiState(
    val isLoading: Boolean = true,
    val variant: ChessVariant = ChessVariant.STANDARD,
    val nodes: List<AnalysisNode> = emptyList(),
    val currentNodeId: Long = 0L,
    val selectedSquare: String? = null,
    val legalDestinations: Set<String> = emptySet(),
    val pendingPromotion: PendingPromotion? = null,
    val isAnalyzing: Boolean = false,
    val evaluationText: String = "0.0",
    val whiteFraction: Float = 0.5f,
    val principalVariation: String = "",
    val depth: Int? = null,
    val engineMessage: String? = null,
    val errorMessage: String? = null,
    val showEvaluation: Boolean = true,
    val flipped: Boolean = false,
    val arrows: List<BoardArrow> = emptyList(),
    val hasLoadedGame: Boolean = false,
    val showExportDialog: Boolean = false,
    val exportPgnText: String = "",
    val exportFenText: String = "",
    val gameResult: String? = null,
    val openingName: String? = null,
    val openingEco: String? = null,
    val openingContinuations: List<AnalysisOpeningContinuation> = emptyList(),
    val openingLoading: Boolean = false,
) {
    val currentNode: AnalysisNode? get() = nodes.firstOrNull { it.id == currentNodeId } ?: nodes.firstOrNull()
    val position: ChessPositionSnapshot? get() = currentNode?.snapshot
    val moveCount: Int get() = currentNode?.ply ?: 0
    val rootFen: String get() = nodes.firstOrNull()?.fen.orEmpty()
    val resultText: String?
        get() = position?.outcome?.takeUnless { it is ChessOutcome.Ongoing }?.describeOutcome()
            ?: gameResult
    val lastMoveSquares: Set<String>
        get() = currentNode?.uci
            ?.takeIf { it.length >= 4 && it[1] != '@' }
            ?.let { setOf(it.take(2), it.substring(2, 4)) }
            .orEmpty()

    val currentPath: List<AnalysisNode>
        get() {
            val byId = nodes.associateBy { it.id }
            val path = mutableListOf<AnalysisNode>()
            var node = currentNode
            while (node != null) {
                path += node
                node = node.parentId?.let(byId::get)
            }
            return path.asReversed()
        }

    val sanMoves: List<String> get() = currentPath.drop(1).mapNotNull { it.san }
    val canGoBack: Boolean get() = currentNode?.parentId != null
    val canGoForward: Boolean get() = nodes.any { it.parentId == currentNodeId }

    fun childrenOf(nodeId: Long): List<AnalysisNode> = nodes.filter { it.parentId == nodeId }
}

class AnalysisViewModel(
    private val engine: ChessGameEngine,
    private val chessCore: ChessCoreGateway,
    private val stockfishEngine: StockfishEngine,
    private val openingCatalog: OpeningCatalog,
    private val openingRecognizer: OpeningRecognizer,
) : ViewModel() {

    private val _state = MutableStateFlow(AnalysisUiState())
    val state: StateFlow<AnalysisUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var analysisJob: Job? = null
    private var moveJob: Job? = null
    private var openingJob: Job? = null
    private var nextNodeId = 1L
    private var engineConfig: EngineConfiguration? = null

    fun load(force: Boolean = false) {
        val current = _state.value
        if (!force && current.nodes.isNotEmpty()) return
        loadJob?.cancel()
        analysisJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val game = engine.activeGame.value
                ?: engine.restoreLatestOngoingGame().getOrNull()
                ?: engine.observeSavedGames().firstOrNull()?.firstOrNull()?.let { summary ->
                    engine.loadGame(summary.gameId).getOrNull()
                }
            if (game == null) {
                val start = chessCore.getVariantStartFen(ChessVariant.STANDARD).getOrNull()
                    ?: return@launch fail("The chess core could not provide the starting position.")
                buildTree(ChessVariant.STANDARD, start, emptyList(), hasGame = false)
            } else if (game.variant.isCustomRulesVariant) {
                fail("Engine analysis is not available for ${game.variant.displayName}.")
            } else {
                buildTree(
                    variant = game.variant,
                    startFen = game.initialFen,
                    movesUci = game.moves.take(game.currentPly).map { it.uci },
                    hasGame = true,
                )
            }
        }
    }

    fun setVariant(variant: ChessVariant) {
        if (variant.isCustomRulesVariant) {
            fail("Engine analysis is not available for ${variant.displayName}.")
            return
        }
        loadJob?.cancel()
        analysisJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val start = if (variant == ChessVariant.FROM_POSITION) {
                chessCore.getStandardStartFen().getOrNull()
            } else {
                chessCore.getVariantStartFen(variant).getOrNull()
            } ?: return@launch fail("The chess core could not start ${variant.displayName}.")
            buildTree(variant, start, emptyList(), hasGame = false)
        }
    }

    fun onSquareClick(square: String) {
        val current = _state.value
        val position = current.position ?: return
        if (current.pendingPromotion != null) return

        val selected = current.selectedSquare
        if (selected == null) {
            if (position.pieces.none { it.square == square && it.piece.side == position.turn }) return
            selectSquare(square)
            return
        }
        if (selected == square) {
            clearSelection()
            return
        }
        val matches = position.legalMoves.filter { it.fromSquare == selected && it.toSquare == square }
        if (matches.isEmpty()) {
            if (position.pieces.any { it.square == square && it.piece.side == position.turn }) {
                selectSquare(square)
            } else {
                clearSelection()
            }
            return
        }
        val promotions = matches.mapNotNull { it.promotion }.distinct()
        if (promotions.isNotEmpty()) {
            _state.update {
                it.copy(
                    pendingPromotion = PendingPromotion(
                        fromSquare = selected,
                        toSquare = square,
                        options = promotions,
                    ),
                )
            }
            return
        }
        makeMove(matches.first().uci)
    }

    fun choosePromotion(role: com.lokeachess.core.rust.ChessPieceRole) {
        val current = _state.value
        val pending = current.pendingPromotion ?: return
        val position = current.position ?: return
        val move = position.legalMoves.firstOrNull {
            it.fromSquare == pending.fromSquare && it.toSquare == pending.toSquare && it.promotion == role
        } ?: return
        _state.update { it.copy(pendingPromotion = null) }
        makeMove(move.uci)
    }

    fun cancelPromotion() {
        _state.update { it.copy(pendingPromotion = null) }
    }

    fun playUci(uci: String) = makeMove(uci)

    fun goToNode(nodeId: Long) {
        if (_state.value.nodes.none { it.id == nodeId }) return
        clearSelection()
        _state.update { it.copy(currentNodeId = nodeId, pendingPromotion = null) }
        analyzeCurrentPosition()
        loadOpeningExplorer()
    }

    fun back() {
        val parent = _state.value.currentNode?.parentId ?: return
        goToNode(parent)
    }

    fun forward() {
        val child = _state.value.childrenOf(_state.value.currentNodeId).firstOrNull() ?: return
        goToNode(child.id)
    }

    fun reset() {
        val root = _state.value.nodes.firstOrNull() ?: return
        goToNode(root.id)
    }

    fun toggleFlip() {
        _state.update { it.copy(flipped = !it.flipped) }
    }

    fun loadOpeningExplorer() {
        val current = _state.value
        val path = current.currentPath.drop(1).mapNotNull { it.uci }
        if (current.variant != ChessVariant.STANDARD) {
            _state.update {
                it.copy(
                    openingName = null,
                    openingEco = null,
                    openingContinuations = emptyList(),
                    openingLoading = false,
                )
            }
            return
        }
        openingJob?.cancel()
        openingJob = viewModelScope.launch {
            _state.update { it.copy(openingLoading = true) }
            val entries = openingCatalog.findByUciPrefix(path, limit = 12).getOrDefault(emptyList())
            val position = current.position
            val continuations = if (position == null) {
                emptyList()
            } else {
                entries.mapNotNull { entry ->
                    val next = entry.uciMoves.getOrNull(path.size) ?: return@mapNotNull null
                    val replay = chessCore.replayGameLine(initialFen = null, movesUci = path + next)
                        .getOrNull() ?: return@mapNotNull null
                    val san = replay.appliedMoves.lastOrNull()?.san ?: return@mapNotNull null
                    AnalysisOpeningContinuation(
                        uci = next,
                        san = san,
                        label = formatSanLine(
                            sanMoves = listOf(san),
                            startingFullMove = position.fullmoveNumber,
                            whiteToMove = position.turn == ChessSide.WHITE,
                        ),
                        openingName = entry.name,
                        eco = entry.eco,
                    )
                }.distinctBy { it.uci }
            }
            // The name comes from the position, not from the move order, so a transposed line
            // is named too; the continuations above stay line-based because they list the
            // catalog's next moves for this exact path.
            val recognized = openingRecognizer.recognize(
                fens = current.currentPath.map { it.fen },
                variant = current.variant,
            ).getOrNull()
            _state.update {
                it.copy(
                    openingLoading = false,
                    openingName = recognized?.name,
                    openingEco = recognized?.eco,
                    openingContinuations = continuations,
                )
            }
        }
    }

    fun toggleEvaluation() {
        val next = !_state.value.showEvaluation
        _state.update { it.copy(showEvaluation = next) }
        if (next) analyzeCurrentPosition()
    }

    fun analyzeCurrentPosition() {
        val current = _state.value
        val position = current.position ?: return
        if (!current.showEvaluation) return
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _state.update { it.copy(isAnalyzing = true, engineMessage = null, errorMessage = null) }
            val config = engineConfiguration(current.variant)
            if (engineConfig != config) {
                stockfishEngine.initialize(config).onFailure { error ->
                    _state.update {
                        it.copy(
                            isAnalyzing = false,
                            engineMessage = "Stockfish unavailable: ${error.message ?: "not installed"}",
                        )
                    }
                    return@launch
                }
                engineConfig = config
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
            val primary = result.primaryVariation
            val sideToMoveIsWhite = position.turn == ChessSide.WHITE
            val pvSan = primary?.pvMovesUci?.take(8)?.let { pv ->
                chessCore.replayVariantGameLine(current.variant, position.fen, pv)
                    .getOrNull()
                    ?.appliedMoves
                    ?.map { it.san }
            }.orEmpty()
            val arrows = result.variations
                .sortedBy { it.multiPvIndex }
                .mapNotNull { variation ->
                    val move = variation.pvMovesUci.firstOrNull()
                        ?.takeIf { it.length >= 4 && it[1] != '@' }
                        ?: return@mapNotNull null
                    BoardArrow(
                        from = move.take(2),
                        to = move.substring(2, 4),
                        color = LichessShapeColors.next(variation.multiPvIndex - 1),
                    )
                }
            _state.update {
                it.copy(
                    isAnalyzing = false,
                    evaluationText = primary?.score?.let { score -> formatEvaluation(score, sideToMoveIsWhite) } ?: "0.0",
                    whiteFraction = primary?.score?.let { score -> whiteEvaluationFraction(score, sideToMoveIsWhite) } ?: 0.5f,
                    principalVariation = formatSanLine(
                        sanMoves = pvSan,
                        startingFullMove = position.fullmoveNumber,
                        whiteToMove = sideToMoveIsWhite,
                    ),
                    depth = primary?.depth,
                    arrows = arrows,
                    engineMessage = null,
                )
            }
        }
    }

    fun importPgn(pgn: String) {
        loadJob?.cancel()
        analysisJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val declaredVariant = Regex("""(?im)^\s*\[\s*Variant\s+"([^"]*)"\s*]""")
                .find(pgn.trimStart('\uFEFF'))
                ?.groupValues
                ?.get(1)
                ?.let(::variantFromPgn)
            if (declaredVariant?.isCustomRulesVariant == true) {
                return@launch fail("Engine analysis is not available for ${declaredVariant.displayName}.")
            }
            val parsed = chessCore.parsePgn(pgn).getOrElse {
                return@launch fail("That PGN could not be read: ${it.message}")
            }
            val variant = parsed.headers
                .firstOrNull { it.key.equals("Variant", ignoreCase = true) }
                ?.value
                ?.let(::variantFromPgn)
                ?: _state.value.variant
            if (variant.isCustomRulesVariant) {
                return@launch fail("Engine analysis is not available for ${variant.displayName}.")
            }
            buildTree(
                variant = variant,
                startFen = parsed.initialFen,
                movesUci = parsed.movesUci,
                hasGame = false,
                result = parsed.outcome.describeOutcome(),
            )
        }
    }

    fun importFen(fen: String) {
        loadJob?.cancel()
        analysisJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val variant = _state.value.variant
            val snapshot = chessCore.inspectVariantPosition(variant, fen).getOrElse {
                return@launch fail("That FEN is not valid for ${variant.displayName}: ${it.message}")
            }
            nextNodeId = 1L
            val root = AnalysisNode(
                id = 0L,
                parentId = null,
                uci = null,
                san = null,
                fen = snapshot.fen,
                ply = 0,
                depth = 0,
                snapshot = snapshot,
            )
            _state.update {
                it.copy(
                    isLoading = false,
                    variant = variant,
                    nodes = listOf(root),
                    currentNodeId = root.id,
                    hasLoadedGame = false,
                    errorMessage = null,
                )
            }
            analyzeCurrentPosition()
        }
    }

    fun exportCurrent() {
        val current = _state.value
        val path = current.currentPath.drop(1)
        viewModelScope.launch {
            val pgn = chessCore.exportPgn(
                headers = listOf(
                    PgnHeaderModel("Event", "Analysis"),
                    PgnHeaderModel("Site", "Lokeachess"),
                    PgnHeaderModel("Variant", current.variant.displayName),
                ),
                initialFen = current.rootFen.takeIf { it.isNotBlank() },
                movesUci = path.mapNotNull { it.uci },
            ).getOrElse {
                fail("Could not export PGN: ${it.message}")
                return@launch
            }
            _state.update {
                it.copy(
                    showExportDialog = true,
                    exportPgnText = pgn,
                    exportFenText = current.position?.fen.orEmpty(),
                )
            }
        }
    }

    fun dismissExportDialog() {
        _state.update { it.copy(showExportDialog = false) }
    }

    fun stopEngine() {
        loadJob?.cancel()
        analysisJob?.cancel()
        moveJob?.cancel()
        viewModelScope.launch { stockfishEngine.cancelSearch() }
    }

    private fun selectSquare(square: String) {
        val position = _state.value.position ?: return
        _state.update {
            it.copy(
                selectedSquare = square,
                legalDestinations = position.legalMoves
                    .filter { move -> move.fromSquare == square }
                    .map { move -> move.toSquare }
                    .toSet(),
            )
        }
    }

    private fun makeMove(uci: String) {
        val current = _state.value
        val position = current.position ?: return
        val existing = current.nodes.firstOrNull {
            it.parentId == current.currentNodeId && it.uci == uci
        }
        if (existing != null) {
            goToNode(existing.id)
            return
        }
        moveJob?.cancel()
        moveJob = viewModelScope.launch {
            val applied = chessCore.applyVariantUciMove(current.variant, position.fen, uci)
                .getOrElse { error ->
                    fail(error.message ?: "That move is not legal in ${current.variant.displayName}.")
                    return@launch
                }
            val node = AnalysisNode(
                id = nextNodeId++,
                parentId = current.currentNodeId,
                uci = applied.uci,
                san = applied.san,
                fen = applied.fenAfter,
                ply = current.moveCount + 1,
                depth = (current.currentNode?.depth ?: 0) + 1,
                snapshot = applied.positionAfter,
            )
            clearSelection()
            _state.update {
                it.copy(
                    nodes = it.nodes + node,
                    currentNodeId = node.id,
                    pendingPromotion = null,
                    errorMessage = null,
                )
            }
            analyzeCurrentPosition()
            loadOpeningExplorer()
        }
    }

    private suspend fun buildTree(
        variant: ChessVariant,
        startFen: String?,
        movesUci: List<String>,
        hasGame: Boolean,
        result: String? = null,
    ) {
        val replay = chessCore.replayVariantGameLine(variant, startFen, movesUci)
            .getOrElse { error ->
                fail("Could not replay this ${variant.displayName} line: ${error.message}")
                return
            }
        val rootSnapshot = chessCore.inspectVariantPosition(variant, replay.initialFen)
            .getOrElse { error ->
                fail("Could not read the starting position: ${error.message}")
                return
            }
        val nodes = mutableListOf(
            AnalysisNode(
                id = 0L,
                parentId = null,
                uci = null,
                san = null,
                fen = replay.initialFen,
                ply = 0,
                depth = 0,
                snapshot = rootSnapshot,
            ),
        )
        var parentId = 0L
        var depth = 1
        var ply = 1
        replay.appliedMoves.forEach { applied ->
            val node = AnalysisNode(
                id = nodes.size.toLong(),
                parentId = parentId,
                uci = applied.uci,
                san = applied.san,
                fen = applied.fenAfter,
                ply = ply,
                depth = depth,
                snapshot = applied.positionAfter,
            )
            nodes += node
            parentId = node.id
            depth += 1
            ply += 1
        }
        nextNodeId = nodes.size.toLong()
        _state.update {
            it.copy(
                isLoading = false,
                variant = variant,
                nodes = nodes,
                currentNodeId = nodes.last().id,
                selectedSquare = null,
                legalDestinations = emptySet(),
                pendingPromotion = null,
                hasLoadedGame = hasGame,
                gameResult = result ?: replay.currentPosition.outcome.describeOutcome(),
                errorMessage = null,
                arrows = emptyList(),
                evaluationText = "0.0",
                whiteFraction = 0.5f,
                principalVariation = "",
                depth = null,
            )
        }
        analyzeCurrentPosition()
        loadOpeningExplorer()
    }

    private fun engineConfiguration(variant: ChessVariant): EngineConfiguration =
        EngineConfiguration.ANALYSIS_DEFAULT.copy(
            uciVariant = variant.uciVariant,
            chess960 = variant == ChessVariant.CHESS960,
            multiPv = 3,
        )

    private fun variantFromPgn(value: String): ChessVariant {
        val tag = value.trim()
        when (tag.lowercase().replace('-', ' ')) {
            "duck", "duck chess", "duckchess" -> return ChessVariant.DUCK_CHESS
        }
        return ChessVariant.entries.firstOrNull {
            it.displayName.equals(tag, ignoreCase = true) ||
                it.name.equals(tag.replace("-", "_"), ignoreCase = true) ||
                it.uciVariant.equals(tag, ignoreCase = true)
        } ?: _state.value.variant
    }

    private fun clearSelection() {
        _state.update { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
    }

    private fun fail(message: String) {
        _state.update {
            it.copy(
                isLoading = false,
                isAnalyzing = false,
                errorMessage = message,
            )
        }
    }

    override fun onCleared() {
        stopEngine()
        super.onCleared()
    }
}


internal fun ChessOutcome.describeOutcome(): String? = when (this) {
    ChessOutcome.Ongoing -> null
    is ChessOutcome.Checkmate -> "${if (winner == ChessSide.WHITE) "White" else "Black"} wins by checkmate"
    is ChessOutcome.VariantWin -> "${if (winner == ChessSide.WHITE) "White" else "Black"} wins"
    is ChessOutcome.Draw -> "Draw by ${reason.describe()}"
}

private fun ChessDrawReason.describe(): String = when (this) {
    ChessDrawReason.STALEMATE -> "stalemate"
    ChessDrawReason.INSUFFICIENT_MATERIAL -> "insufficient material"
    ChessDrawReason.THREEFOLD_REPETITION -> "threefold repetition"
    ChessDrawReason.FIVEFOLD_REPETITION -> "fivefold repetition"
    ChessDrawReason.FIFTY_MOVE_RULE -> "the fifty-move rule"
    ChessDrawReason.SEVENTY_FIVE_MOVE_RULE -> "the seventy-five-move rule"
    ChessDrawReason.AGREEMENT -> "agreement"
    ChessDrawReason.VARIANT_DRAW -> "the variant rules"
}
