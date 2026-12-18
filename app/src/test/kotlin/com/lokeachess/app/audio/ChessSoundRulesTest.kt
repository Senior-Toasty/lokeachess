package com.lokeachess.app.audio

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.stockfish.DifficultyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessSoundRulesTest {

    @Test
    fun aQuietMoveIsAPlacement() {
        assertEquals(ChessSound.MOVE, ChessSoundRules.forMove(move(), GameStatus.ONGOING, ChessVariant.STANDARD))
    }

    @Test
    fun takingAPieceIsACapture() {
        val capture = move(
            uci = "d2d4",
            captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN),
        )

        assertEquals(ChessSound.CAPTURE, ChessSoundRules.forMove(capture, GameStatus.ONGOING, ChessVariant.STANDARD))
    }

    @Test
    fun anEnPassantCaptureIsACapture() {
        val enPassant = move(uci = "e5d6", isEnPassant = true)

        assertEquals(ChessSound.CAPTURE, ChessSoundRules.forMove(enPassant, GameStatus.ONGOING, ChessVariant.STANDARD))
    }

    @Test
    fun castlingHasItsOwnSound() {
        assertEquals(
            ChessSound.CASTLE,
            ChessSoundRules.forMove(move(uci = "e1g1", isCastling = true), GameStatus.ONGOING, ChessVariant.STANDARD),
        )
    }

    @Test
    fun promotionHasItsOwnSound() {
        assertEquals(
            ChessSound.PROMOTION,
            ChessSoundRules.forMove(
                move(uci = "e7e8q", promotion = ChessPieceRole.QUEEN),
                GameStatus.ONGOING,
                ChessVariant.STANDARD,
            ),
        )
    }

    @Test
    fun aPromotionCaptureSoundsLikeAPromotion() {
        val promotionCapture = move(
            uci = "e7d8q",
            captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.ROOK),
            promotion = ChessPieceRole.QUEEN,
        )

        assertEquals(
            ChessSound.PROMOTION,
            ChessSoundRules.forMove(promotionCapture, GameStatus.ONGOING, ChessVariant.STANDARD),
        )
    }

    @Test
    fun aCheckingMoveSoundsLikeCheck() {
        assertEquals(
            ChessSound.CHECK,
            ChessSoundRules.forMove(move(uci = "d1h5", isCheck = true), GameStatus.ONGOING, ChessVariant.STANDARD),
        )
    }

    @Test
    fun checkmateOverridesCheck() {
        val mating = move(uci = "d1h5", isCheck = true, isCheckmate = true)

        assertEquals(ChessSound.CHECKMATE, ChessSoundRules.forMove(mating, GameStatus.CHECKMATE, ChessVariant.STANDARD))
        assertEquals(
            ChessSound.CHECKMATE,
            ChessSoundRules.forMove(mating, GameStatus.VARIANT_WIN, ChessVariant.STANDARD),
        )
        assertEquals(ChessSound.CHECKMATE, ChessSoundRules.forMove(mating, GameStatus.ONGOING, ChessVariant.STANDARD))
    }

    @Test
    fun anAtomicCaptureExplodes() {
        val capture = move(
            uci = "d2d4",
            captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN),
        )

        assertEquals(
            ChessSound.EXPLOSION,
            ChessSoundRules.forMove(capture, GameStatus.ONGOING, ChessVariant.ATOMIC),
        )
        assertTrue(ChessSoundRules.isExplosion(capture, ChessVariant.ATOMIC))
    }

    @Test
    fun anAtomicEnPassantExplodes() {
        val enPassant = move(uci = "e5d6", isEnPassant = true)

        assertEquals(
            ChessSound.EXPLOSION,
            ChessSoundRules.forMove(enPassant, GameStatus.ONGOING, ChessVariant.ATOMIC),
        )
    }

    @Test
    fun onlyAtomicExplodes() {
        val capture = move(
            uci = "d2d4",
            captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN),
        )

        ChessVariant.entries
            .filter { it != ChessVariant.ATOMIC }
            .forEach { variant ->
                assertFalse(
                    "$variant must not explode",
                    ChessSoundRules.isExplosion(capture, variant),
                )
                assertEquals(
                    ChessSound.CAPTURE,
                    ChessSoundRules.forMove(capture, GameStatus.ONGOING, variant),
                )
            }
    }

    @Test
    fun aQuietAtomicMoveIsStillAPlacement() {
        assertEquals(
            ChessSound.MOVE,
            ChessSoundRules.forMove(move(), GameStatus.ONGOING, ChessVariant.ATOMIC),
        )
    }

    @Test
    fun aMatingAtomicCaptureStillEndsTheGameOutLoud() {
        val mating = move(
            uci = "d1h5",
            captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN),
            isCheck = true,
            isCheckmate = true,
        )

        assertEquals(
            ChessSound.CHECKMATE,
            ChessSoundRules.forMove(mating, GameStatus.CHECKMATE, ChessVariant.ATOMIC),
        )
    }

    @Test
    fun anAtomicCaptureSoundsOnTheStateChange() {
        val capture = move(captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN))
        val before = game(variant = ChessVariant.ATOMIC, moves = emptyList())
        val after = game(variant = ChessVariant.ATOMIC, moves = listOf(capture))

        assertEquals(
            ChessSound.EXPLOSION,
            ChessSoundRules.forTransition(before, after, firstEmission = false),
        )
    }

    @Test
    fun theExplosionCarriesThreeVariations() {
        assertEquals(3, ChessSound.EXPLOSION.resourceIds.size)
        assertEquals(ChessSound.EXPLOSION.resourceIds.first(), ChessSound.EXPLOSION.resourceId)
        assertTrue(ChessSound.EXPLOSION.resourceIds.distinct().size == 3)
        ChessSound.entries
            .filter { it != ChessSound.EXPLOSION }
            .forEach { assertEquals("$it should have one sample", 1, it.resourceIds.size) }
    }

    @Test
    fun aNewGameStartsTheBoard() {
        val first = game(gameId = "first-game")
        val next = game(gameId = "second-game", moves = listOf(move()))

        assertEquals(
            ChessSound.GAME_START,
            ChessSoundRules.forTransition(null, next, firstEmission = false),
        )
        assertEquals(
            ChessSound.GAME_START,
            ChessSoundRules.forTransition(first, next, firstEmission = false),
        )
    }

    @Test
    fun theStateTheScreenStartsWithIsSilent() {
        assertNull(ChessSoundRules.forTransition(null, game(), firstEmission = true))
        assertNull(ChessSoundRules.forTransition(null, null, firstEmission = true))
    }

    @Test
    fun aPlayedMoveSoundsOnTheStateChange() {
        val capture = move(captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN))
        val before = game(moves = emptyList())
        val after = game(moves = listOf(capture))

        assertEquals(
            ChessSound.CAPTURE,
            ChessSoundRules.forTransition(before, after, firstEmission = false),
        )
    }

    @Test
    fun aClockTickOrAnUndoIsSilent() {
        val withMove = game(moves = listOf(move()))

        assertNull(ChessSoundRules.forTransition(withMove, withMove, firstEmission = false))
        assertNull(
            ChessSoundRules.forTransition(withMove, game(moves = emptyList()), firstEmission = false),
        )
        assertNull(ChessSoundRules.forTransition(withMove, null, firstEmission = false))
    }

    private fun move(
        uci: String = "e2e4",
        captured: ChessPieceModel? = null,
        promotion: ChessPieceRole? = null,
        isCheck: Boolean = false,
        isCheckmate: Boolean = false,
        isCastling: Boolean = false,
        isEnPassant: Boolean = false,
    ) = MoveRecord(
        plyIndex = 0,
        uci = uci,
        san = uci,
        fenBefore = "before",
        fenAfter = "after",
        movedSide = ChessSide.WHITE,
        capturedPiece = captured,
        promotion = promotion,
        isCheck = isCheck,
        isCheckmate = isCheckmate,
        isCastling = isCastling,
        isEnPassant = isEnPassant,
        whiteRemainingMsBefore = 0,
        blackRemainingMsBefore = 0,
        whiteRemainingMsAfter = 0,
        blackRemainingMsAfter = 0,
    )

    private fun game(
        gameId: String = "sound-test",
        moves: List<MoveRecord> = emptyList(),
        status: GameStatus = GameStatus.ONGOING,
        variant: ChessVariant = ChessVariant.STANDARD,
    ) = ChessGameState(
        gameId = gameId,
        whitePlayerName = "White",
        blackPlayerName = "Black",
        initialFen = "start",
        difficulty = DifficultyLevel.DEFAULT,
        variant = variant,
        position = ChessPositionSnapshot(
            fen = "start",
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
            castlingRights = "KQkq",
            enPassantSquare = null,
            pieces = emptyList(),
            legalMoves = emptyList(),
            outcome = ChessOutcome.Ongoing,
        ),
        moves = moves,
        currentPly = moves.size,
        status = status,
        winner = null,
        drawReason = null,
        clockConfig = ChessClockConfig.UNTIMED,
        clock = ClockSnapshot(
            config = ChessClockConfig.UNTIMED,
            whiteRemainingMs = 0,
            blackRemainingMs = 0,
            activeSide = null,
            isRunning = false,
            timedOutSide = null,
        ),
        createdAtEpochMs = 0,
        updatedAtEpochMs = 0,
    )
}
