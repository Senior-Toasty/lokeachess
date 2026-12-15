package com.lokeachess.app.ui.screens.game

import com.lokeachess.core.chess.game.BoardOrientationMode
import com.lokeachess.core.rust.ChessSide
import org.junit.Assert.assertEquals
import org.junit.Test

class GameOrientationTest {

    @Test
    fun computerGamePutsPlayerAtBottomForEverySide() {
        assertEquals(
            ChessSide.WHITE,
            resolveBottomSide(BoardOrientationMode.AUTO_TURN, true, ChessSide.WHITE, flipped = false),
        )
        assertEquals(
            ChessSide.BLACK,
            resolveBottomSide(BoardOrientationMode.AUTO_TURN, true, ChessSide.BLACK, flipped = false),
        )
    }

    @Test
    fun overTheBoardStartsWhiteAtBottomAndFlipStillWorks() {
        assertEquals(
            ChessSide.WHITE,
            resolveBottomSide(BoardOrientationMode.AUTO_TURN, false, ChessSide.WHITE, flipped = false),
        )
        assertEquals(
            ChessSide.BLACK,
            resolveBottomSide(BoardOrientationMode.AUTO_TURN, false, ChessSide.WHITE, flipped = true),
        )
    }

    @Test
    fun manualOrientationWinsAfterExplicitFlip() {
        assertEquals(
            ChessSide.BLACK,
            resolveBottomSide(BoardOrientationMode.MANUAL_BLACK, true, ChessSide.WHITE, flipped = false),
        )
        assertEquals(
            ChessSide.WHITE,
            resolveBottomSide(BoardOrientationMode.MANUAL_WHITE, true, ChessSide.BLACK, flipped = true),
        )
    }
}
