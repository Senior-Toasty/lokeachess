package com.lokeachess.app.data

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardPalettesTest {

    @Test
    fun parsesSixAndEightDigitHex() {
        assertNotNull(BoardPalettes.parseHexColor("#00523E"))
        assertNotNull(BoardPalettes.parseHexColor("00523E"))
        assertNotNull(BoardPalettes.parseHexColor("#8000523E"))
        assertNull(BoardPalettes.parseHexColor("nope"))
        assertNull(BoardPalettes.parseHexColor("#12345"))
    }

    @Test
    fun luminanceOrdersWhiteAboveBlack() {
        val white = BoardPalettes.parseHexColor("#FFFFFF")!!
        val black = BoardPalettes.parseHexColor("#000000")!!
        assertTrue(BoardPalettes.relativeLuminance(white) > BoardPalettes.relativeLuminance(black))
        assertEquals(1f, BoardPalettes.relativeLuminance(white), 0.001f)
        assertEquals(0f, BoardPalettes.relativeLuminance(black), 0.001f)
    }

    @Test
    fun derivedPalettesAlwaysSeparateLightAndDarkSquares() {
        val palettes = listOf(
            ThemePalette(
                name = "Wabi-Sabi",
                primary = "#6750A4",
                accent = "#7D5260",
                background = "#F5F0E8",
                surface = "#F5F0E8",
                text = "#1D1B20",
            ),
            ThemePalette(
                name = "Neon Dusk",
                primary = "#00E5FF",
                accent = "#FF4081",
                background = "#101014",
                surface = "#1A1A20",
                text = "#F5F5F5",
            ),
        )
        val boardPalettes = BoardPalettes.fromThemePalettes(palettes)
        assertEquals(2, boardPalettes.size)
        boardPalettes.forEach { palette ->
            val light = BoardPalettes.relativeLuminance(palette.lightSquare)
            val dark = BoardPalettes.relativeLuminance(palette.darkSquare)
            assertTrue("light square must be lighter than dark", light > dark)
            assertTrue("palette id must be stable", palette.id.startsWith("palette_"))
        }
    }

    @Test
    fun boardColorsKeepPieceOutlinesContrasting() {
        val palettes = BoardPalettes.fromThemePalettes(
            listOf(
                ThemePalette(
                    name = "Neon Dusk",
                    primary = "#00E5FF",
                    accent = "#FF4081",
                    background = "#101014",
                    surface = "#1A1A20",
                    text = "#F5F5F5",
                ),
            ),
        )
        val colors = AppPreferences().toBoardColors(palettes.single())
        assertEquals(0xFF1E2024.toInt(), colors.pieceOutline.toArgb())
        assertEquals(0xFFF8FAF7.toInt(), colors.blackPieceOutline.toArgb())
    }

    @Test
    fun resolveFallsBackToFirstBuiltIn() {
        assertEquals("mint_club", BoardPalettes.resolve("unknown", BoardPalettes.builtIn).id)
        assertEquals("sky_mist", BoardPalettes.resolve("sky_mist", BoardPalettes.builtIn).id)
    }
}
