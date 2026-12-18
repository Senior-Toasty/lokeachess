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
import com.lokeachess.core.stockfish.DifficultyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChessSoundRulesTest {

    @Test
    fun aQuietMoveIsAPlacement() {
        assertEquals(ChessSound.MOVE, ChessSoundRules.forMove(move(), GameStatus.ONGOING))
    }

    @Test
    fun takingAPieceIsACapture() {
        val capture = move(
            uci = "d2d4",
            captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN),
        )

        assertEquals(ChessSound.CAPTURE, ChessSoundRules.forMove(capture, GameStatus.ONGOING))
    }

    @Test
    fun anEnPassantCaptureIsACapture() {
        val enPassant = move(uci = "e5d6", isEnPassant = true)

        assertEquals(ChessSound.CAPTURE, ChessSoundRules.forMove(enPassant, GameStatus.ONGOING))
    }

    @Test
    fun castlingHasItsOwnSound() {
        assertEquals(
            ChessSound.CASTLE,
            ChessSoundRules.forMove(move(uci = "e1g1", isCastling = true), GameStatus.ONGOING),
        )
    }

    @Test
    fun promotionHasItsOwnSound() {
        assertEquals(
            ChessSound.PROMOTION,
            ChessSoundRules.forMove(
                move(uci = "e7e8q", promotion = ChessPieceRole.QUEEN),
                GameStatus.ONGOING,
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
            ChessSoundRules.forMove(promotionCapture, GameStatus.ONGOING),
        )
    }

    @Test
    fun aCheckingMoveSoundsLikeCheck() {
        assertEquals(
            ChessSound.CHECK,
            ChessSoundRules.forMove(move(uci = "d1h5", isCheck = true), GameStatus.ONGOING),
        )
    }

    @Test
    fun checkmateOverridesCheck() {
        val mating = move(uci = "d1h5", isCheck = true, isCheckmate = true)

        assertEquals(ChessSound.CHECKMATE, ChessSoundRules.forMove(mating, GameStatus.CHECKMATE))
        assertEquals(
            ChessSound.CHECKMATE,
            ChessSoundRules.forMove(mating, GameStatus.VARIANT_WIN),
        )
        assertEquals(ChessSound.CHECKMATE, ChessSoundRules.forMove(mating, GameStatus.ONGOING))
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
    ) = ChessGameState(
        gameId = gameId,
        whitePlayerName = "White",
        blackPlayerName = "Black",
        initialFen = "start",
        difficulty = DifficultyLevel.DEFAULT,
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
