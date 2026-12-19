package com.lokeachess.core.chess.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PositionKeysTest {

    private val afterE4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -"
    private val afterE4C5 = "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -"

    @Test
    fun theKeyIsTheOneTheGeneratorWrites() {
        // Values read from the shipped catalog (`SELECT hex(pos_key)`), so the app and the
        // database can never drift apart unnoticed.
        assertEquals("cdf483a0532dd9225275fdcebc6f5835", PositionKeys.of(afterE4))
        assertEquals("0ddb095b36beff00a7010cd9fdcfb98c", PositionKeys.of(afterE4C5))
    }

    @Test
    fun theMoveCountersAndTheEnPassantFieldAreNotPartOfTheKey() {
        val withCounters = "$afterE4 0 1"
        val withEnPassant = afterE4.replace(" b KQkq -", " b KQkq e3")
        assertEquals(PositionKeys.of(afterE4), PositionKeys.of(withCounters))
        assertEquals(PositionKeys.of(afterE4), PositionKeys.of(withEnPassant))
    }

    @Test
    fun castlingOrderAndDuplicatesDoNotChangeTheKey() {
        val reordered = afterE4.replace(" b KQkq ", " b qkQK ")
        val duplicated = afterE4.replace(" b KQkq ", " b KQkqKQ ")
        assertEquals(PositionKeys.of(afterE4), PositionKeys.of(reordered))
        assertEquals(PositionKeys.of(afterE4), PositionKeys.of(duplicated))
    }

    @Test
    fun castlingRightsAndTheSideToMoveDoChangeTheKey() {
        val noRights = afterE4.replace(" b KQkq ", " b - ")
        val otherSide = afterE4.replace(" b KQkq ", " w KQkq ")
        assertNotEquals(PositionKeys.of(afterE4), PositionKeys.of(noRights))
        assertNotEquals(PositionKeys.of(afterE4), PositionKeys.of(otherSide))
    }

    @Test
    fun theDescriptionKeepsTheEnPassantSquareForTieBreaks() {
        assertEquals("-", PositionKeys.describe(afterE4)?.enPassant)
        assertEquals("e3", PositionKeys.describe(afterE4.replace(" b KQkq -", " b KQkq e3"))?.enPassant)
        assertEquals("e3", PositionKeys.enPassantOf("8/8/8/8/8/8/8/8 b - e3"))
        assertEquals("-", PositionKeys.enPassantOf("8/8/8/8/8/8/8/8 b -"))
    }

    @Test
    fun anythingThatIsNotAPositionHasNoKey() {
        assertNull(PositionKeys.of(""))
        assertNull(PositionKeys.of("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w"))
        assertNull(PositionKeys.of("not a board at all w - -"))
        assertNull(PositionKeys.of("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR x - -"))
        assertNull(PositionKeys.of("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w AX -"))
        assertNull(PositionKeys.of("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - z9"))
    }
}
