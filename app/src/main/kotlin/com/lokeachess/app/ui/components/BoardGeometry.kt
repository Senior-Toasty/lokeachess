package com.lokeachess.app.ui.components

import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.LegalMoveModel
import com.lokeachess.core.stockfish.EngineScore
import kotlin.math.exp

/**
 * Board coordinate helpers. Files run `a`..`h`, ranks `1`..`8`.
 */
object BoardGeometry {
    const val BOARD_SIDE = 8

    fun squareName(file: Int, rank: Int): String? {
        if (file !in 0 until BOARD_SIDE || rank !in 0 until BOARD_SIDE) return null
        return "${('a' + file)}${rank + 1}"
    }

    fun parseSquare(square: String): Pair<Int, Int>? {
        if (square.length == 2) {
            // Fast path: board squares arrive already normalised as `e4`.
            val file = square[0] - 'a'
            val rank = square[1] - '1'
            if (file in 0 until BOARD_SIDE && rank in 0 until BOARD_SIDE) return file to rank
        }
        val normalized = square.trim().lowercase()
        if (normalized.length != 2) return null
        val file = normalized[0] - 'a'
        val rank = normalized[1] - '1'
        if (file !in 0 until BOARD_SIDE || rank !in 0 until BOARD_SIDE) return null
        return file to rank
    }

    /**
     * Row/column for rendering. Row 0 is the top of the screen.
     */
    fun renderPosition(square: String, flipped: Boolean): Pair<Int, Int>? {
        val (file, rank) = parseSquare(square) ?: return null
        val row = if (flipped) rank else BOARD_SIDE - 1 - rank
        val column = if (flipped) BOARD_SIDE - 1 - file else file
        return row to column
    }

    fun squareAtRenderPosition(row: Int, column: Int, flipped: Boolean): String? {
        if (row !in 0 until BOARD_SIDE || column !in 0 until BOARD_SIDE) return null
        val rank = if (flipped) row else BOARD_SIDE - 1 - row
        val file = if (flipped) BOARD_SIDE - 1 - column else column
        return squareName(file, rank)
    }

    fun pieceAt(pieces: List<BoardPieceModel>, square: String): ChessPieceModel? {
        if (square.length == 2 && isNormalisedSquare(square)) {
            return pieces.firstOrNull { it.square == square }?.piece
        }
        val normalized = square.trim().lowercase()
        return pieces.firstOrNull { it.square == normalized }?.piece
    }

    private fun isNormalisedSquare(square: String): Boolean {
        val file = square[0] - 'a'
        val rank = square[1] - '1'
        return file in 0 until BOARD_SIDE && rank in 0 until BOARD_SIDE
    }

    /**
     * Index of the board by square. The board resolves a piece for all 64 squares on every
     * recomposition, so a map beats scanning the piece list 64 times.
     */
    fun piecesBySquare(pieces: List<BoardPieceModel>): Map<String, ChessPieceModel> {
        if (pieces.isEmpty()) return emptyMap()
        val map = HashMap<String, ChessPieceModel>(pieces.size * 2)
        for (entry in pieces) {
            map[entry.square] = entry.piece
        }
        return map
    }

    fun promotionOptions(fromSquare: String, toSquare: String, legalMoves: List<LegalMoveModel>): List<ChessPieceRole> =
        legalMoves
            .filter { it.fromSquare == fromSquare && it.toSquare == toSquare }
            .mapNotNull { it.promotion }
            .distinct()

    fun destinationSquares(fromSquare: String, legalMoves: List<LegalMoveModel>): Set<String> =
        legalMoves.filter { it.fromSquare == fromSquare }.map { it.toSquare }.toSet()

    fun lastMoveSquares(lastMove: LegalMoveModel?): Set<String> = when {
        lastMove == null -> emptySet()
        lastMove.isDuckMove || lastMove.isDrop -> setOf(lastMove.toSquare)
        else -> setOf(lastMove.fromSquare, lastMove.toSquare)
    }

    fun kingSquare(pieces: List<BoardPieceModel>, side: com.lokeachess.core.rust.ChessSide): String? =
        pieces.firstOrNull { it.piece.side == side && it.piece.role == ChessPieceRole.KING }?.square

    /**
     * Atomic chess explodes the destination square and all eight neighbours.
     */
    fun atomicExplosionSquares(uci: String?): Set<String> {
        if (uci == null || uci.length < 4) return emptySet()
        val destination = uci.substring(2, 4)
        val (file, rank) = parseSquare(destination) ?: return emptySet()
        return buildSet {
            for (fileOffset in -1..1) {
                for (rankOffset in -1..1) {
                    squareName(file + fileOffset, rank + rankOffset)?.let(::add)
                }
            }
        }
    }

    /**
     * Squares that should animate after a move. A move without a capture has no
     * effect; Atomic captures use the explosion area and other variants pulse
     * only the destination square.
     */
    fun captureEffectSquares(
        variant: ChessVariant,
        uci: String?,
        isCapture: Boolean,
    ): Set<String> {
        if (!isCapture || uci == null || uci.length < 4) return emptySet()
        return if (variant == ChessVariant.ATOMIC) {
            atomicExplosionSquares(uci)
        } else {
            setOf(uci.substring(2, 4))
        }
    }
}

data class MovePair(
    val number: Int,
    val whiteSan: String?,
    val blackSan: String?,
)

fun buildMovePairs(sanMoves: List<String>): List<MovePair> {
    val pairs = mutableListOf<MovePair>()
    var index = 0
    var number = 1
    while (index < sanMoves.size) {
        val white = sanMoves[index]
        val black = sanMoves.getOrNull(index + 1)
        pairs += MovePair(number = number, whiteSan = white, blackSan = black)
        index += 2
        number += 1
    }
    return pairs
}

/**
 * Formats a UCI engine score from White's point of view.
 */
fun formatEvaluation(score: EngineScore, sideToMoveIsWhite: Boolean): String {
    val sign = if (sideToMoveIsWhite) 1 else -1
    return when (score) {
        is EngineScore.Centipawns -> {
            val whiteCp = score.cp * sign
            val pawns = whiteCp / 100.0
            val prefix = if (whiteCp >= 0) "+" else "-"
            "%s%.1f".format(prefix, kotlin.math.abs(pawns))
        }

        is EngineScore.Mate -> {
            val whiteMate = score.moves * sign
            if (whiteMate > 0) "M$whiteMate" else "-M${kotlin.math.abs(whiteMate)}"
        }
    }
}

/**
 * Fraction of the evaluation bar occupied by White (0f = Black winning, 1f = White winning).
 */
fun whiteEvaluationFraction(score: EngineScore, sideToMoveIsWhite: Boolean): Float = when (score) {
    is EngineScore.Mate -> {
        val whiteMate = score.moves * if (sideToMoveIsWhite) 1 else -1
        if (whiteMate > 0) 1f else 0f
    }

    is EngineScore.Centipawns -> {
        val whiteCp = score.cp * if (sideToMoveIsWhite) 1 else -1
        val clamped = whiteCp.coerceIn(-1000, 1000) / 100.0
        1f / (1f + exp(-clamped / 2.5).toFloat())
    }
}

fun pieceDisplayName(piece: ChessPieceModel): String {
    val color = if (piece.side == com.lokeachess.core.rust.ChessSide.WHITE) "white" else "black"
    val role = when (piece.role) {
        ChessPieceRole.PAWN -> "pawn"
        ChessPieceRole.KNIGHT -> "knight"
        ChessPieceRole.BISHOP -> "bishop"
        ChessPieceRole.ROOK -> "rook"
        ChessPieceRole.QUEEN -> "queen"
        ChessPieceRole.KING -> "king"
    }
    return "$color $role"
}
