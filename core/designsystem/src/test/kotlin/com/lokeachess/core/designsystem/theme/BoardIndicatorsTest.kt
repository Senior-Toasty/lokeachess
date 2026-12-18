package com.lokeachess.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardIndicatorsTest {

    private val indicators = BoardIndicators(
        legal = Color(0xFF00523E),
        capture = Color(0xFF00523E),
        selection = Color(0xFFAC331B),
    )

    @Test
    fun contrastRatioFollowsWcag() {
        assertEquals(21f, BoardIndicatorContrast.contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, BoardIndicatorContrast.contrastRatio(Color.White, Color.White), 0.001f)
    }

    @Test
    fun aToneThatAlreadyStandsOutIsKeptExactly() {
        val base = Color(0xFF102030)
        assertEquals(base, BoardIndicatorContrast.on(Color.White, base, alpha = 1f))
        assertEquals(Color(0xFFF0F0F0), BoardIndicatorContrast.on(Color.Black, Color(0xFFF0F0F0), alpha = 1f))
    }

    @Test
    fun aToneThatMatchesTheSquareIsPushedAwayFromIt() {
        val square = Color(0xFF94C9B1)
        val tone = BoardIndicatorContrast.on(square, square, BoardIndicators.DOT_ALPHA)
        assertNotEquals(square, tone)
        assertTrue(
            BoardIndicatorContrast.renderedContrast(tone, square, BoardIndicators.DOT_ALPHA) >=
                BoardIndicatorContrast.MIN_CONTRAST,
        )
    }

    @Test
    fun lightSquaresDarkenTheToneAndDarkSquaresLightenIt() {
        val accent = Color(0xFF7A9E8A)
        val onLight = BoardIndicatorContrast.on(Color(0xFFFAFBF9), accent, BoardIndicators.DOT_ALPHA)
        val onDark = BoardIndicatorContrast.on(Color(0xFF1B1F1D), accent, BoardIndicators.DOT_ALPHA)
        assertTrue(
            BoardIndicatorContrast.relativeLuminance(onLight) <
                BoardIndicatorContrast.relativeLuminance(onDark),
        )
    }

    @Test
    fun theAdjustedToneKeepsTheHueOfThePalette() {
        val cases = listOf(
            Color(0xFF292F91) to Color(0xFF1B1F5E),
            Color(0xFF4A1528) to Color(0xFF300E1A),
            Color(0xFFB6D94C) to Color(0xFFB6D94C),
            Color(0xFFFF6F3C) to Color(0xFFA64827),
        )
        cases.forEach { (base, square) ->
            val tone = BoardIndicatorContrast.on(square, base, BoardIndicators.DOT_ALPHA)
            val difference = kotlin.math.abs(BoardIndicatorContrast.hueOf(base) - BoardIndicatorContrast.hueOf(tone))
            assertTrue(
                "hue drifted from ${BoardIndicatorContrast.hueOf(base)} to ${BoardIndicatorContrast.hueOf(tone)}",
                minOf(difference, 1f - difference) < 0.01f,
            )
        }
    }

    @Test
    fun thePaletteHueSurvivesTheAdjustmentWhenItCan() {
        val accent = Color(0xFF00523E)
        val onLight = BoardIndicatorContrast.on(Color(0xFFFAFBF9), accent, BoardIndicators.DOT_ALPHA)
        assertTrue(onLight.green > onLight.red)
        assertTrue(onLight.green > onLight.blue)
    }

    @Test
    fun everyHueOnEveryLightnessStaysVisibleAtTheDotAlpha() {
        for (hue in 0 until 360 step 15) {
            for (step in 0..10) {
                val lightness = (step / 10f).coerceIn(0.02f, 0.98f)
                val square = Color.hsl(hue.toFloat(), 0.45f, lightness)
                val tone = BoardIndicatorContrast.on(square, square, BoardIndicators.DOT_ALPHA)
                val contrast = BoardIndicatorContrast.renderedContrast(tone, square, BoardIndicators.DOT_ALPHA)
                assertTrue(
                    "hue $hue lightness $lightness gave $contrast",
                    contrast >= BoardIndicatorContrast.MIN_CONTRAST,
                )
            }
        }
    }

    @Test
    fun eachIndicatorIsPaintedWithItsOwnAlpha() {
        val square = Color(0xFF94C9B1)
        // Color stores alpha in 8 bits, so 0.7 comes back as 179/255.
        assertEquals(BoardIndicators.DOT_ALPHA, indicators.legalOn(square).alpha, 0.01f)
        assertEquals(BoardIndicators.RING_ALPHA, indicators.captureOn(square).alpha, 0.01f)
        assertEquals(BoardIndicators.BORDER_ALPHA, indicators.selectionOn(square).alpha, 0.01f)
    }

    @Test
    fun paintedIndicatorsAreVisibleOnTheSquareTheyAreDrawnOn() {
        val squares = listOf(
            Color(0xFFFAFBF9),
            Color(0xFF94C9B1),
            Color(0xFF1B1F1D),
            Color(0xFF3E6B57),
            Color(0xFF7A9E8A),
        )
        squares.forEach { square ->
            listOf(
                indicators.legalOn(square),
                indicators.captureOn(square),
                indicators.selectionOn(square),
            ).forEach { painted ->
                val contrast = BoardIndicatorContrast.visibleContrast(painted, square)
                assertTrue("contrast $contrast on $square", contrast >= BoardIndicatorContrast.MIN_CONTRAST)
            }
        }
    }

    @Test
    fun aRestyledBoardCopyAlsoRestyledItsIndicators() {
        val restyled = defaultBoardColors(darkTheme = false).copy(
            legalDestination = Color(0xFF4A1528).copy(alpha = 0.48f),
            selection = Color(0xFF292F91).copy(alpha = 0.32f),
        )
        assertEquals(Color(0xFF4A1528), restyled.indicators.legal)
        assertEquals(Color(0xFF4A1528), restyled.indicators.capture)
        assertEquals(Color(0xFF292F91), restyled.indicators.selection)
    }

    @Test
    fun boardColoursDeriveTheirTonesFromTheExistingPaletteTints() {
        val colors = BoardColors(
            lightSquare = Color(0xFFFAFBF9),
            darkSquare = Color(0xFF94C9B1),
            highlight = Color(0xFFF7E57C),
            selection = Color(0xFF00523E).copy(alpha = 0.34f),
            lastMove = Color(0xFFF7E57C).copy(alpha = 0.55f),
            legalDestination = Color(0xFFAC331B).copy(alpha = 0.48f),
            coordinateOnLight = Color.Black,
            coordinateOnDark = Color.White,
            checkGlow = Color(0xFFBA1A1A).copy(alpha = 0.55f),
            whitePieceFill = Color.White,
            blackPieceFill = Color(0xFF1E2024),
            pieceOutline = Color(0xFF1E2024),
        )
        assertEquals(Color(0xFFAC331B), colors.indicators.legal)
        assertEquals(Color(0xFF00523E), colors.indicators.selection)
    }
}
