package com.lokeachess.core.chess.game

import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.LegalMoveModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PremoveQueueTest {

    @Test
    fun oneModeReplacesTheQueuedPremove() {
        val queue = PremoveQueue()
            .enqueue(Premove("e2", "e4"), PremoveMode.ONE)
            .enqueue(Premove("g1", "f3"), PremoveMode.ONE)

        assertEquals(listOf(Premove("g1", "f3")), queue.moves)
    }

    @Test
    fun multipleModeKeepsTheQueueInOrder() {
        val queue = PremoveQueue()
            .enqueue(Premove("e2", "e4"), PremoveMode.MULTIPLE)
            .enqueue(Premove("g1", "f3"), PremoveMode.MULTIPLE)

        assertEquals(listOf(Premove("e2", "e4"), Premove("g1", "f3")), queue.moves)
        assertEquals(setOf("e2", "g1"), queue.origins)
        assertEquals(mapOf("e4" to 1, "f3" to 2), queue.destinations)
    }

    @Test
    fun theDerivedViewsFollowTheQueue() {
        val one = PremoveQueue().enqueue(Premove("e2", "e4"), PremoveMode.MULTIPLE)
        assertEquals(setOf("e2"), one.origins)
        assertEquals(mapOf("e4" to 1), one.destinations)
        assertEquals(one.origins, one.origins)
        assertEquals(one.destinations, one.destinations)

        val two = one.enqueue(Premove("g1", "f3"), PremoveMode.MULTIPLE)
        assertEquals(setOf("e2", "g1"), two.origins)
        assertEquals(mapOf("e4" to 1, "f3" to 2), two.destinations)

        val dropped = two.dropFirst()
        assertEquals(setOf("g1"), dropped.origins)
        assertEquals(mapOf("f3" to 1), dropped.destinations)
    }

    @Test
    fun theSamePieceCannotBeQueuedTwiceInARow() {
        val queue = PremoveQueue()
            .enqueue(Premove("e2", "e4"), PremoveMode.MULTIPLE)
            .enqueue(Premove("e2", "e3"), PremoveMode.MULTIPLE)

        assertEquals(listOf(Premove("e2", "e4")), queue.moves)
    }

    @Test
    fun offModeKeepsTheQueueEmpty() {
        assertTrue(PremoveQueue().enqueue(Premove("e2", "e4"), PremoveMode.OFF).isEmpty)
    }

    @Test
    fun theQueueIsCapped() {
        var queue = PremoveQueue()
        repeat(PremoveQueue.MAX_QUEUED + 3) { index ->
            val from = if (index % 2 == 0) "a1" else "h1"
            queue = queue.enqueue(Premove(from, "b$index"), PremoveMode.MULTIPLE)
        }

        assertEquals(PremoveQueue.MAX_QUEUED, queue.size)
    }

    @Test
    fun theHeadIsPlayedAndTheRestStaysQueued() {
        val queue = PremoveQueue(
            listOf(Premove("e2", "e4"), Premove("g1", "f3")),
        )

        val resolution = PremoveRules.resolve(queue, position(legal("e2", "e4")))

        assertEquals(
            PremoveResolution.Play(Premove("e2", "e4"), PremoveQueue(listOf(Premove("g1", "f3")))),
            resolution,
        )
    }

    @Test
    fun anUnplayableHeadDropsTheWholePlan() {
        val queue = PremoveQueue(
            listOf(Premove("e2", "e4"), Premove("g1", "f3")),
        )

        val resolution = PremoveRules.resolve(queue, position(legal("g1", "f3")))

        assertEquals(PremoveResolution.DropAll, resolution)
    }

    @Test
    fun anEmptyQueueDoesNothing() {
        assertEquals(PremoveResolution.Idle, PremoveRules.resolve(PremoveQueue(), position()))
    }

    @Test
    fun aPremoveWithTheWrongPromotionIsNotPlayable() {
        val queue = PremoveQueue(listOf(Premove("e7", "e8", ChessPieceRole.ROOK)))
        val moves = listOf(legal("e7", "e8", ChessPieceRole.QUEEN))

        assertEquals(PremoveResolution.DropAll, PremoveRules.resolve(queue, position(*moves.toTypedArray())))
    }

    @Test
    fun cancelTapMatchesAnyQueuedSquare() {
        val queue = PremoveQueue(listOf(Premove("e2", "e4"), Premove("g1", "f3")))

        assertTrue(PremoveRules.isCancelTap(queue, "e2"))
        assertTrue(PremoveRules.isCancelTap(queue, "f3"))
        assertFalse(PremoveRules.isCancelTap(queue, "d2"))
    }

    @Test
    fun premovesAreAvailableAgainstTheComputerOnItsTurn() {
        assertEquals(PremoveAvailability.AVAILABLE, availability())
    }

    @Test
    fun premovesAreOffWhenTheSettingIsOff() {
        assertEquals(PremoveAvailability.TURNED_OFF, availability(mode = PremoveMode.OFF))
    }

    @Test
    fun duckChessHasNoPremoves() {
        assertEquals(
            PremoveAvailability.NO_PREMOVES_IN_THIS_VARIANT,
            availability(variant = ChessVariant.DUCK_CHESS),
        )
    }

    @Test
    fun premovesNeedAnOpponentWhoseMoveIsUnknown() {
        assertEquals(
            PremoveAvailability.NOT_THE_OPPONENTS_TURN,
            availability(isPlayerTurn = true),
        )
        assertEquals(
            PremoveAvailability.NOT_THE_OPPONENTS_TURN,
            availability(gameOngoing = false),
        )
        assertEquals(
            PremoveAvailability.ONLY_AGAINST_THE_COMPUTER,
            availability(isComputerGame = false),
        )
    }

    private fun availability(
        mode: PremoveMode = PremoveMode.ONE,
        isComputerGame: Boolean = true,
        gameOngoing: Boolean = true,
        isPlayerTurn: Boolean = false,
        variant: ChessVariant = ChessVariant.STANDARD,
    ) = PremoveRules.availability(mode, isComputerGame, gameOngoing, isPlayerTurn, variant)

    private fun legal(
        from: String,
        to: String,
        promotion: ChessPieceRole? = null,
    ) = LegalMoveModel(
        uci = "$from$to",
        san = to,
        fromSquare = from,
        toSquare = to,
        promotion = promotion,
        isCapture = false,
        isCastling = false,
        isEnPassant = false,
    )

    private fun position(vararg moves: LegalMoveModel) = ChessPositionSnapshot(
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
}
