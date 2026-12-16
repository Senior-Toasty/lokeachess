package com.lokeachess.app.ui.components

import com.lokeachess.core.rust.ChessVariant
import org.junit.Assert.assertEquals
import org.junit.Test

class LichessVariantCopyTest {

    @Test
    fun namesAndDescriptionsMatchTheReferenceCopy() {
        val expected = mapOf(
            ChessVariant.STANDARD to ("Standard" to "Standard rules of chess (FIDE)"),
            ChessVariant.CHESS960 to ("Chess960" to "The starting position of the home rank pieces is randomised."),
            ChessVariant.KING_OF_THE_HILL to ("King of the Hill" to "Bring your King to the centre to win the game."),
            ChessVariant.THREE_CHECK to ("Three-Check" to "Check your opponent 3 times to win the game."),
            ChessVariant.CRAZYHOUSE to ("Crazyhouse" to "Captured pieces can be dropped back on the board instead of moving a piece."),
            ChessVariant.ANTICHESS to ("Antichess" to "Lose all your pieces (or get stalemated) to win the game."),
            ChessVariant.ATOMIC to ("Atomic" to "Nuke your opponent's king to win."),
            ChessVariant.HORDE to ("Horde" to "One side has a large number of pawns, the other has a normal army."),
            ChessVariant.RACING_KINGS to ("Racing Kings" to "Get your king to the other side of the board to win."),
            ChessVariant.FROM_POSITION to ("From Position" to "Standard chess from a custom position."),
            ChessVariant.DUCK_CHESS to (
                "Duck Chess" to
                    "After every move, place the duck on an empty square. The duck blocks all pieces and gives no check."
                ),
            ChessVariant.FOG_OF_WAR to (
                "Fog of War" to
                    "You only see your own pieces and the squares they can reach. There is no check; capture the enemy king to win."
                ),
        )
        expected.forEach { (variant, copy) ->
            assertEquals(copy.first, variant.displayName)
            assertEquals(copy.second, variant.lichessDescription())
        }
    }
}
