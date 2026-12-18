package com.lokeachess.core.chess.game

import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.LegalMoveModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PremoveRulesTest {

    @Test
    fun premoveBecomesLegalAfterComputerMove() {
        val premove = Premove("e4", "d5")
        val position = position(
            move("e4d5", "e4", "d5", isCapture = true),
            move("e4e5", "e4", "e5"),
        )

        assertTrue(PremoveRules.isPlayable(premove, position))
    }

    @Test
    fun premoveBecomesIllegalAndIsDropped() {
        val premove = Premove("e4", "d5")
        val position = position(move("e4e5", "e4", "e5"))

        assertFalse(PremoveRules.isPlayable(premove, position))
    }

    @Test
    fun promotionPremoveRequiresTheQueuedRole() {
        val queen = Premove("e7", "e8", ChessPieceRole.QUEEN)
        val position = position(
            move("e7e8q", "e7", "e8", promotion = ChessPieceRole.QUEEN),
            move("e7e8n", "e7", "e8", promotion = ChessPieceRole.KNIGHT),
        )

        assertTrue(PremoveRules.isPlayable(queen, position))
        assertFalse(PremoveRules.isPlayable(queen.copy(promotion = ChessPieceRole.BISHOP), position))
    }

    @Test
    fun castlingPremoveMatchesTheKingDestination() {
        val premove = Premove("e1", "g1")
        val position = position(move("e1g1", "e1", "g1", isCastling = true))

        assertTrue(PremoveRules.isPlayable(premove, position))
    }

    @Test
    fun tappingTheQueuedPremoveCancelsIt() {
        val premove = Premove("e2", "e4")

        val queue = PremoveQueue(listOf(premove))
        assertTrue(PremoveRules.isCancelTap(queue, "e2"))
        assertTrue(PremoveRules.isCancelTap(queue, "e4"))
        assertFalse(PremoveRules.isCancelTap(queue, "d4"))
        assertFalse(PremoveRules.isCancelTap(PremoveQueue(), "e2"))
    }

    @Test
    fun endedPositionDropsAPremove() {
        val premove = Premove("e4", "d5")
        val position = position(move("e4d5", "e4", "d5")).copy(
            outcome = ChessOutcome.Checkmate(winner = ChessSide.WHITE),
        )

        assertFalse(PremoveRules.isPlayable(premove, position))
    }

    @Test
    fun targetsAreTheSquaresTheCoreOffered() {
        val targets = listOf(
            PremoveTarget("e8", promotes = true),
            PremoveTarget("d8", promotes = true),
            PremoveTarget("e6", promotes = false),
        )

        assertEquals(setOf("e8", "d8", "e6"), PremoveRules.targets(targets))
    }

    @Test
    fun onlyPromotingTargetsOfferPromotionChoices() {
        assertEquals(
            listOf(
                ChessPieceRole.QUEEN,
                ChessPieceRole.ROOK,
                ChessPieceRole.BISHOP,
                ChessPieceRole.KNIGHT,
            ),
            PremoveRules.promotionChoices(PremoveTarget("e8", promotes = true)),
        )
        assertTrue(PremoveRules.promotionChoices(PremoveTarget("e6", promotes = false)).isEmpty())
        assertTrue(PremoveRules.promotionChoices(null).isEmpty())
    }

    private fun position(vararg moves: LegalMoveModel): ChessPositionSnapshot =
        ChessPositionSnapshot(
            fen = "8/8/8/8/8/8/8/8 w - - 0 1",
            turn = ChessSide.WHITE,
            isCheck = false,
            isCheckmate = false,
            isStalemate = false,
            isInsufficientMaterial = false,
            canClaimThreefoldRepetition = false,
            isFivefoldRepetition = false,
            canClaimFiftyMoveRule = false,
            isSeventyFiveMoveRule = false,
            halfmoveClock = 0,
            fullmoveNumber = 1,
            castlingRights = "-",
            enPassantSquare = null,
            pieces = emptyList(),
            legalMoves = moves.toList(),
            outcome = ChessOutcome.Ongoing,
        )

    private fun move(
        uci: String,
        from: String,
        to: String,
        promotion: ChessPieceRole? = null,
        isCapture: Boolean = false,
        isCastling: Boolean = false,
    ): LegalMoveModel = LegalMoveModel(
        uci = uci,
        san = uci,
        fromSquare = from,
        toSquare = to,
        promotion = promotion,
        isCapture = isCapture,
        isCastling = isCastling,
        isEnPassant = false,
    )
}
