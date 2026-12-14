package com.lokeachess.app.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.lokeachess.core.designsystem.theme.themedPieceColors
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemedPieceColorsTest {

    private val primaries = listOf(
        Color(0xFF00523E),
        Color(0xFF1A3F8F),
        Color(0xFF6A1B4D),
        Color(0xFF2E4A7D),
        Color(0xFF4A3B8F),
    )

    @Test
    fun whiteAndBlackPiecesRemainDistinguishableForEveryPrimary() {
        primaries.forEach { primary ->
            val pieces = themedPieceColors(primary)
            assertTrue(
                "White fill should be lighter than black fill for $primary",
                pieces.whiteFill.luminance() > pieces.blackFill.luminance(),
            )
            assertTrue(pieces.whiteShade.luminance() < pieces.whiteFill.luminance())
            assertTrue(pieces.whiteHighlight.luminance() > pieces.whiteFill.luminance())
            assertTrue(pieces.blackShade.luminance() < pieces.blackFill.luminance())
            assertTrue(pieces.blackHighlight.luminance() > pieces.blackFill.luminance())
        }
    }

    @Test
    fun outlinesContrastWithTheirPieceFills() {
        val pieces = themedPieceColors(Color(0xFF00523E))
        assertNotEquals(pieces.whiteFill, pieces.outline)
        assertNotEquals(pieces.blackFill, pieces.blackOutline)
        assertTrue(pieces.outline.luminance() < pieces.whiteFill.luminance())
        assertTrue(pieces.blackOutline.luminance() > pieces.blackFill.luminance())
    }
}
