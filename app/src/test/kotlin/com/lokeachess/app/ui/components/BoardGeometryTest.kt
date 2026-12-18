package com.lokeachess.app.ui.components

import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.LegalMoveModel
import com.lokeachess.core.stockfish.EngineScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardGeometryTest {
    @Test
    fun atomicExplosionCoversDestinationAndNeighbours() {
        assertEquals(
            setOf("e4", "d3", "e3", "f3", "d4", "f4", "d5", "e5", "f5"),
            BoardGeometry.atomicExplosionSquares("d2e4"),
        )
        assertEquals(emptySet<String>(), BoardGeometry.atomicExplosionSquares(null))
    }


    @Test
    fun squareNamesRoundTrip() {
        assertEquals("a1", BoardGeometry.squareName(0, 0))
        assertEquals("h8", BoardGeometry.squareName(7, 7))
        assertEquals(0 to 0, BoardGeometry.parseSquare("a1"))
        assertEquals(7 to 7, BoardGeometry.parseSquare("H8"))
        assertNull(BoardGeometry.parseSquare("i9"))
        assertNull(BoardGeometry.parseSquare("a"))
    }

    @Test
    fun renderPositionRespectsOrientation() {
        assertEquals(7 to 0, BoardGeometry.renderPosition("a1", flipped = false))
        assertEquals(0 to 0, BoardGeometry.renderPosition("a8", flipped = false))
        assertEquals(0 to 7, BoardGeometry.renderPosition("a1", flipped = true))
        assertEquals(7 to 7, BoardGeometry.renderPosition("a8", flipped = true))
        assertEquals("a1", BoardGeometry.squareAtRenderPosition(7, 0, flipped = false))
        assertEquals("a1", BoardGeometry.squareAtRenderPosition(0, 7, flipped = true))
    }

    @Test
    fun destinationSquaresOnlyIncludeSelectedOrigin() {
        val moves = listOf(
            legalMove("e2", "e4"),
            legalMove("e2", "e3"),
            legalMove("d2", "d4"),
        )
        assertEquals(setOf("e4", "e3"), BoardGeometry.destinationSquares("e2", moves))
    }

    @Test
    fun lastMoveSquaresHandleDropsAndDuckMoves() {
        val drop = legalMove("", "e4").copy(uci = "P@e4", isDrop = true)
        assertEquals(setOf("e4"), BoardGeometry.lastMoveSquares(drop))
        val duck = legalMove("", "d5").copy(uci = "D@d5", isDuckMove = true)
        assertEquals(setOf("d5"), BoardGeometry.lastMoveSquares(duck))
        assertEquals(
            setOf("e2", "e4"),
            BoardGeometry.lastMoveSquares(legalMove("e2", "e4")),
        )
    }

    @Test
    fun promotionOptionsAreDistinctForTarget() {
        val moves = listOf(
            legalMove("e7", "e8", ChessPieceRole.QUEEN),
            legalMove("e7", "e8", ChessPieceRole.ROOK),
            legalMove("e7", "d8", ChessPieceRole.QUEEN),
        )
        assertEquals(
            listOf(ChessPieceRole.QUEEN, ChessPieceRole.ROOK),
            BoardGeometry.promotionOptions("e7", "e8", moves),
        )
    }

    @Test
    fun kingSquareFindsMatchingSide() {
        val pieces = listOf(
            BoardPieceModel("e1", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.KING)),
            BoardPieceModel("e8", ChessPieceModel(ChessSide.BLACK, ChessPieceRole.KING)),
        )
        assertEquals("e1", BoardGeometry.kingSquare(pieces, ChessSide.WHITE))
        assertEquals("e8", BoardGeometry.kingSquare(pieces, ChessSide.BLACK))
    }

    @Test
    fun evaluationFormatsFromWhitePerspective() {
        assertEquals("+1.5", formatEvaluation(EngineScore.Centipawns(150), sideToMoveIsWhite = true))
        assertEquals("+1.5", formatEvaluation(EngineScore.Centipawns(-150), sideToMoveIsWhite = false))
        assertEquals("-0.4", formatEvaluation(EngineScore.Centipawns(-40), sideToMoveIsWhite = true))
        assertEquals("M3", formatEvaluation(EngineScore.Mate(3), sideToMoveIsWhite = true))
        assertEquals("M3", formatEvaluation(EngineScore.Mate(-3), sideToMoveIsWhite = false))
        assertEquals("-M2", formatEvaluation(EngineScore.Mate(2), sideToMoveIsWhite = false))
    }

    @Test
    fun evaluationFractionTracksAdvantage() {
        assertEquals(1f, whiteEvaluationFraction(EngineScore.Mate(2), sideToMoveIsWhite = true), 0.0001f)
        assertEquals(0f, whiteEvaluationFraction(EngineScore.Mate(2), sideToMoveIsWhite = false), 0.0001f)
        val winning = whiteEvaluationFraction(EngineScore.Centipawns(900), sideToMoveIsWhite = true)
        val losing = whiteEvaluationFraction(EngineScore.Centipawns(900), sideToMoveIsWhite = false)
        assertTrue(winning > 0.9f)
        assertTrue(losing < 0.1f)
    }

    @Test
    fun pieceIndexMatchesLinearLookup() {
        val pieces = listOf(
            BoardPieceModel("e4", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)),
            BoardPieceModel("d5", ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN)),
            BoardPieceModel("a1", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.ROOK)),
        )
        val index = BoardGeometry.piecesBySquare(pieces)
        for (row in 0 until BoardGeometry.BOARD_SIDE) {
            for (column in 0 until BoardGeometry.BOARD_SIDE) {
                val square = BoardGeometry.squareAtRenderPosition(row, column, flipped = false)!!
                assertEquals(BoardGeometry.pieceAt(pieces, square), index[square])
            }
        }
        assertEquals(3, index.size)
        assertTrue(BoardGeometry.piecesBySquare(emptyList()).isEmpty())
    }

    @Test
    fun squareParsingNormalisesInput() {
        assertEquals(4 to 3, BoardGeometry.parseSquare("e4"))
        assertEquals(4 to 3, BoardGeometry.parseSquare(" E4 "))
        assertEquals(0 to 0, BoardGeometry.parseSquare("a1"))
        assertEquals(null, BoardGeometry.parseSquare("j9"))
        assertEquals(null, BoardGeometry.parseSquare("e"))
        val pieces = listOf(BoardPieceModel("e4", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)))
        assertEquals(ChessPieceRole.PAWN, BoardGeometry.pieceAt(pieces, "E4")?.role)
        assertEquals(ChessPieceRole.PAWN, BoardGeometry.pieceAt(pieces, " e4 ")?.role)
    }

    private fun legalMove(
        from: String,
        to: String,
        promotion: ChessPieceRole? = null,
    ) = LegalMoveModel(
        uci = from + to + (promotion?.name?.first()?.lowercase() ?: ""),
        san = "$from$to",
        fromSquare = from,
        toSquare = to,
        promotion = promotion,
        isCapture = false,
        isCastling = false,
        isEnPassant = false,
        capturedRole = null,
    )
}
