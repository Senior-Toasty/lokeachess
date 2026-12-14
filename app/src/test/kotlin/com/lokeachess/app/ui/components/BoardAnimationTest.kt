package com.lokeachess.app.ui.components

import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardAnimationTest {

    @Test
    fun normalMoveTranslatesAndCaptureFades() {
        val old = listOf(
            piece("e2", ChessSide.WHITE, ChessPieceRole.PAWN),
            piece("d5", ChessSide.BLACK, ChessPieceRole.PAWN),
        )
        val next = listOf(
            piece("e4", ChessSide.WHITE, ChessPieceRole.PAWN),
            piece("d5", ChessSide.BLACK, ChessPieceRole.PAWN),
        )
        val (translations, fades) = preparePieceAnimations(old, next)
        assertEquals(1, translations.size)
        assertEquals("e2", translations.first().fromSquare)
        assertEquals("e4", translations.first().toSquare)
        assertTrue(fades.isEmpty())
    }

    @Test
    fun captureFadesTheRemovedPiece() {
        val old = listOf(
            piece("e4", ChessSide.WHITE, ChessPieceRole.PAWN),
            piece("d5", ChessSide.BLACK, ChessPieceRole.PAWN),
        )
        val next = listOf(piece("d5", ChessSide.WHITE, ChessPieceRole.PAWN))
        val (translations, fades) = preparePieceAnimations(old, next)
        assertEquals(1, translations.size)
        assertEquals("e4", translations.first().fromSquare)
        assertEquals("d5", translations.first().toSquare)
        assertEquals(listOf("d5"), fades.map { it.square })
    }

    @Test
    fun castlingTranslatesKingAndRook() {
        val old = listOf(
            piece("e1", ChessSide.WHITE, ChessPieceRole.KING),
            piece("h1", ChessSide.WHITE, ChessPieceRole.ROOK),
        )
        val next = listOf(
            piece("g1", ChessSide.WHITE, ChessPieceRole.KING),
            piece("f1", ChessSide.WHITE, ChessPieceRole.ROOK),
        )
        val (translations, fades) = preparePieceAnimations(old, next)
        assertEquals(2, translations.size)
        assertTrue(fades.isEmpty())
        assertEquals(setOf("e1" to "g1", "h1" to "f1"), translations.map { it.fromSquare to it.toSquare }.toSet())
    }

    @Test
    fun promotionFadesPawnAndDoesNotSlideTheNewQueen() {
        val old = listOf(piece("e7", ChessSide.WHITE, ChessPieceRole.PAWN))
        val next = listOf(piece("e8", ChessSide.WHITE, ChessPieceRole.QUEEN))
        val (translations, fades) = preparePieceAnimations(old, next)
        assertTrue(translations.isEmpty())
        assertEquals(listOf("e7"), fades.map { it.square })
    }

    @Test
    fun crazyhouseDropAppearsWithoutAnimation() {
        val old = listOf(piece("e1", ChessSide.WHITE, ChessPieceRole.KING))
        val next = old + piece("d4", ChessSide.WHITE, ChessPieceRole.KNIGHT)
        val (translations, fades) = preparePieceAnimations(old, next)
        assertTrue(translations.isEmpty())
        assertTrue(fades.isEmpty())
    }

    private fun piece(square: String, side: ChessSide, role: ChessPieceRole) =
        BoardPieceModel(square = square, piece = ChessPieceModel(side = side, role = role))
}
