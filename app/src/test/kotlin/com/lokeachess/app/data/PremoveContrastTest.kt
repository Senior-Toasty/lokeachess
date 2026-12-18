package com.lokeachess.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.designsystem.theme.PremoveColors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The premove highlight must stay visible on both squares of every shipped palette, including the
 * ones whose board is already red (Sangria uses #C0392B for its light squares).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PremoveContrastTest {

    @Test
    fun everyPaletteKeepsThePremoveRedVisibleOnBothSquares() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val palettes = PaletteAssetLoader(context).load()
        assertTrue("palette asset should not be empty", palettes.isNotEmpty())

        val boardPalettes = BoardPalettes.fromThemePalettes(palettes)
        boardPalettes.forEach { palette ->
            val colors = AppPreferences().toBoardColors(palette)
            val red = PremoveColors.forBoard(palette.lightSquare, palette.darkSquare)
            val onLight = PremoveColors.distance(red, palette.lightSquare)
            val onDark = PremoveColors.distance(red, palette.darkSquare)
            assertTrue(
                "${palette.name}: premove red too close to the light square ($onLight)",
                onLight >= MIN_DISTANCE,
            )
            assertTrue(
                "${palette.name}: premove red too close to the dark square ($onDark)",
                onDark >= MIN_DISTANCE,
            )
            assertTrue(
                "${palette.name}: destination tone must keep the chosen red",
                colors.premoveBadge == red,
            )
        }
    }

    @Test
    fun theChosenToneIsTheOneThatStaysFurthestFromBothSquares() {
        val boards = listOf(
            "#F5F0E8" to "#B8A88A",
            "#4A4A52" to "#1A1A20",
            "#0B0B0F" to "#16161C",
        )
        boards.forEach { (lightHex, darkHex) ->
            val light = BoardPalettes.parseHexColor(lightHex)!!
            val dark = BoardPalettes.parseHexColor(darkHex)!!
            val chosen = PremoveColors.forBoard(light, dark)
            val deep = minOf(
                PremoveColors.distance(PremoveColors.Deep, light),
                PremoveColors.distance(PremoveColors.Deep, dark),
            )
            val bright = minOf(
                PremoveColors.distance(PremoveColors.Bright, light),
                PremoveColors.distance(PremoveColors.Bright, dark),
            )
            val expected = if (bright > deep) PremoveColors.Bright else PremoveColors.Deep
            assertTrue("$lightHex/$darkHex picked $chosen instead of $expected", chosen == expected)
        }
    }

    @Test
    fun nearBlackBoardsTakeTheBrightRed() {
        val chosen = PremoveColors.forBoard(
            lightSquare = BoardPalettes.parseHexColor("#0B0B0F")!!,
            darkSquare = BoardPalettes.parseHexColor("#16161C")!!,
        )

        assertTrue("near black boards need the bright red", chosen == PremoveColors.Bright)
    }

    private companion object {
        /** A CIE76 difference of 20 is a clearly visible change of colour. */
        const val MIN_DISTANCE = 20f
    }
}
