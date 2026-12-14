package com.lokeachess.app.ui.screens.analysis

import com.lokeachess.core.chess.analysis.ClassifiedMove
import com.lokeachess.core.chess.analysis.EngineVariationEvaluation
import com.lokeachess.core.chess.analysis.MoveClassification
import com.lokeachess.core.chess.analysis.MoveClassificationInput
import com.lokeachess.core.chess.analysis.MoveClassifier
import com.lokeachess.core.chess.analysis.PositionEvaluation
import com.lokeachess.core.chess.analysis.SacrificeEvidence
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.EngineScore
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.StockfishEngine
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class MoveAnalysis(
    val ply: Int,
    val move: MoveRecord,
    val classification: MoveClassification?,
    val winProbabilityBefore: Double?,
    val winProbabilityAfter: Double?,
    val winProbabilityDrop: Double?,
    val bestMoveUci: String?,
    val before: PositionEvaluation?,
    val after: PositionEvaluation?,
)

/**
 * Analyses every position of a game once, then classifies each move from the
 * evaluations before and after it. Searches are sequential so a single UCI
 * process is never asked to run two games' worth of work at once.
 */
class GameAnalyzer(
    private val stockfishEngine: StockfishEngine,
    private val chessCore: ChessCoreGateway,
    private val openingCatalog: OpeningCatalog,
) {
    suspend fun analyze(
        game: ChessGameState,
        depth: Int = 12,
        multiPv: Int = 3,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): List<MoveAnalysis> {
        val moves = game.moves.take(game.currentPly)
        if (moves.isEmpty()) return emptyList()

        val fens = buildList {
            add(game.initialFen)
            moves.forEach { add(it.fenAfter) }
        }
        val positions = fens.map { fen ->
            chessCore.inspectPosition(fen).getOrNull()
        }
        val evaluations = ArrayList<PositionEvaluation?>(fens.size)
        val total = fens.size

        fens.forEachIndexed { index, fen ->
            currentCoroutineContext().ensureActive()
            stockfishEngine.cancelSearch()
            val position = positions[index]
            val evaluation = if (position == null || position.legalMoves.isEmpty()) {
                terminalEvaluation(position)
            } else {
                stockfishEngine.analyzePosition(
                    fen = fen,
                    limits = EngineSearchLimits(depth = depth, multiPv = multiPv),
                ).getOrNull()?.toPositionEvaluation()
            }
            evaluations += evaluation
            onProgress(index + 1, total)
        }

        val results = ArrayList<MoveAnalysis>(moves.size)
        var previousClassification: MoveClassification? = null
        moves.forEachIndexed { index, move ->
            currentCoroutineContext().ensureActive()
            val before = evaluations.getOrNull(index)
            val after = evaluations.getOrNull(index + 1)
            val book = isBookMove(game, moves, index)
            val sacrifice = sacrificeEvidence(
                beforePosition = positions.getOrNull(index),
                afterPosition = positions.getOrNull(index + 1),
                move = move,
            )
            val classified: ClassifiedMove? = MoveClassifier.classify(
                MoveClassificationInput(
                    mover = move.movedSide,
                    moveUci = move.uci,
                    isBookMove = book,
                    before = before,
                    after = after,
                    previousOpponentClassification = previousClassification,
                    sacrifice = sacrifice,
                ),
            )
            previousClassification = classified?.classification
            results += MoveAnalysis(
                ply = index + 1,
                move = move,
                classification = classified?.classification,
                winProbabilityBefore = classified?.winProbabilityBefore,
                winProbabilityAfter = classified?.winProbabilityAfter,
                winProbabilityDrop = classified?.winProbabilityDrop,
                bestMoveUci = classified?.bestMoveUci ?: before?.bestMoveUci,
                before = before,
                after = after,
            )
        }
        return results
    }

    private suspend fun isBookMove(
        game: ChessGameState,
        moves: List<MoveRecord>,
        index: Int,
    ): Boolean {
        val prefix = moves.take(index).map { it.uci }
        val entries = openingCatalog.findByUciPrefix(prefix, limit = 1).getOrNull().orEmpty()
        return entries.isNotEmpty() || (index == 0 && prefix.isEmpty() && entries.isNotEmpty())
    }

    private fun terminalEvaluation(position: ChessPositionSnapshot?): PositionEvaluation? {
        if (position == null) return null
        val score = when {
            position.isCheckmate -> EngineScore.Mate(0)
            position.isStalemate || position.isInsufficientMaterial -> EngineScore.Centipawns(0)
            else -> return null
        }
        return PositionEvaluation(score = score, bestMoveUci = null, variations = emptyList())
    }

    private fun com.lokeachess.core.stockfish.EngineSearchResult.toPositionEvaluation(): PositionEvaluation {
        val variations = variations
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
        val primary = primaryVariation
        return PositionEvaluation(
            score = primary?.score ?: EngineScore.Centipawns(0),
            bestMoveUci = bestMoveUci.takeUnless { it.isBlank() || it == "(none)" },
            variations = variations,
            depth = primary?.depth,
        )
    }

    private fun sacrificeEvidence(
        beforePosition: ChessPositionSnapshot?,
        afterPosition: ChessPositionSnapshot?,
        move: MoveRecord,
    ): SacrificeEvidence? {
        if (move.isDrop || beforePosition == null || afterPosition == null) return null
        val from = move.uci.take(2)
        val to = move.uci.substring(2, 4)
        val movedPiece = beforePosition.pieces.firstOrNull { it.square == from } ?: return null
        val movedRole = move.promotion ?: movedPiece.piece.role
        if (movedRole == ChessPieceRole.PAWN || movedRole == ChessPieceRole.KING) return null
        val movedValue = pieceValue(movedRole)
        val capturedValue = move.capturedPiece?.let { pieceValue(it.role) } ?: 0
        val materialLoss = movedValue - capturedValue
        if (materialLoss <= 0) return null
        val opponentCanCapture = afterPosition.legalMoves.any {
            it.toSquare == to && it.isCapture
        }
        return SacrificeEvidence(
            materialLossCp = materialLoss,
            opponentCanCapture = opponentCanCapture,
        )
    }

    private fun pieceValue(role: ChessPieceRole): Int = when (role) {
        ChessPieceRole.PAWN -> 100
        ChessPieceRole.KNIGHT -> 320
        ChessPieceRole.BISHOP -> 330
        ChessPieceRole.ROOK -> 500
        ChessPieceRole.QUEEN -> 900
        ChessPieceRole.KING -> 0
    }
}
