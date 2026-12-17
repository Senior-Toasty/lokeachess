package com.lokeachess.core.chess.game

import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.LegalMoveModel

data class Premove(
    val fromSquare: String,
    val toSquare: String,
    val promotion: ChessPieceRole? = null,
)

object PremoveRules {
    fun matches(move: LegalMoveModel, premove: Premove): Boolean =
        move.fromSquare == premove.fromSquare &&
            move.toSquare == premove.toSquare &&
            move.promotion == premove.promotion

    fun isPlayable(premove: Premove, position: ChessPositionSnapshot): Boolean =
        position.outcome == ChessOutcome.Ongoing &&
            position.legalMoves.any { matches(it, premove) }

    fun targets(moves: List<LegalMoveModel>): Set<String> = moves.map { it.toSquare }.toSet()

    fun isCancelTap(premove: Premove?, square: String): Boolean =
        premove != null && (square == premove.fromSquare || square == premove.toSquare)
}
