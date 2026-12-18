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

/**
 * A square the core offers for a premove. [promotes] is true when the premove lands a pawn on the
 * last rank, so the UI can ask which piece to promote to before queueing.
 */
data class PremoveTarget(
    val square: String,
    val promotes: Boolean,
)

object PremoveRules {
    fun matches(move: LegalMoveModel, premove: Premove): Boolean =
        move.fromSquare == premove.fromSquare &&
            move.toSquare == premove.toSquare &&
            move.promotion == premove.promotion

    fun isPlayable(premove: Premove, position: ChessPositionSnapshot): Boolean =
        position.outcome == ChessOutcome.Ongoing &&
            position.legalMoves.any { matches(it, premove) }

    fun targets(targets: List<PremoveTarget>): Set<String> = targets.map { it.square }.toSet()

    /** Promotion choices for a premove that lands on the last rank, otherwise none. */
    fun promotionChoices(target: PremoveTarget?): List<ChessPieceRole> =
        if (target?.promotes == true) PROMOTION_CHOICES else emptyList()

    private val PROMOTION_CHOICES = listOf(
        ChessPieceRole.QUEEN,
        ChessPieceRole.ROOK,
        ChessPieceRole.BISHOP,
        ChessPieceRole.KNIGHT,
    )

    fun isCancelTap(premove: Premove?, square: String): Boolean =
        premove != null && (square == premove.fromSquare || square == premove.toSquare)
}
