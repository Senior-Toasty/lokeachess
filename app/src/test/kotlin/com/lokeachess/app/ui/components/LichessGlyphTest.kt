package com.lokeachess.app.ui.components

import com.lokeachess.core.rust.ChessVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LichessGlyphTest {

    @Test
    fun everyVariantUsesTheReferenceGlyphExceptDuck() {
        assertEquals(LichessGlyph.STANDARD, ChessVariant.STANDARD.lichessGlyph())
        assertEquals(LichessGlyph.CHESS960, ChessVariant.CHESS960.lichessGlyph())
        assertEquals(LichessGlyph.FROM_POSITION, ChessVariant.FROM_POSITION.lichessGlyph())
        assertEquals(LichessGlyph.ANTICHESS, ChessVariant.ANTICHESS.lichessGlyph())
        assertEquals(LichessGlyph.KING_OF_THE_HILL, ChessVariant.KING_OF_THE_HILL.lichessGlyph())
        assertEquals(LichessGlyph.THREE_CHECK, ChessVariant.THREE_CHECK.lichessGlyph())
        assertEquals(LichessGlyph.ATOMIC, ChessVariant.ATOMIC.lichessGlyph())
        assertEquals(LichessGlyph.HORDE, ChessVariant.HORDE.lichessGlyph())
        assertEquals(LichessGlyph.RACING_KINGS, ChessVariant.RACING_KINGS.lichessGlyph())
        assertEquals(LichessGlyph.CRAZYHOUSE, ChessVariant.CRAZYHOUSE.lichessGlyph())
    }

    @Test
    fun glyphsHaveDistinctCodepoints() {
        val points = ChessVariant.entries
            .filter { it != ChessVariant.DUCK_CHESS }
            .map { it.lichessGlyph().codePoint }
        assertEquals(points.size, points.distinct().size)
        assertTrue(points.all { it in 0xe000..0xf8ff })
    }

    @Test
    fun duckChessDrawsItsOwnIcon() {
        assertTrue(ChessVariant.DUCK_CHESS.usesOwnVariantArtwork())
        assertTrue(ChessVariant.entries.minus(ChessVariant.DUCK_CHESS).none { it.usesOwnVariantArtwork() })
    }
}
