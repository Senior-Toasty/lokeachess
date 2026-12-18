package com.lokeachess.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.lokeachess.app.data.AppPreferences
import com.lokeachess.app.data.BoardPalette
import com.lokeachess.app.data.BoardPalettes
import com.lokeachess.app.data.ThemePalette
import com.lokeachess.app.data.toBoardColors
import com.lokeachess.app.data.toLokeTheme
import com.lokeachess.core.designsystem.theme.BoardColors
import com.lokeachess.core.designsystem.theme.BoardIndicatorContrast
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every shipped palette is checked against the real board colours the app renders.
 *
 * The dot, the capture ring and the selection border are drawn over the square (and over
 * the highlight wash when a square carries one), so the check composites them exactly the
 * way [ChessBoard] does and requires WCAG non-text contrast.
 */
class BoardIndicatorContrastTest {

    private val minimum = BoardIndicatorContrast.MIN_CONTRAST

    @Test
    fun everyShippedPaletteKeepsItsIndicatorsVisible() {
        val palettes = BoardPalettes.fromThemePalettes(loadShippedPalettes())
        assertTrue("expected the shipped palette set", palettes.size > 200)

        val failures = mutableListOf<String>()
        palettes.forEach { palette ->
            val colors = AppPreferences().toBoardColors(palette)
            failures += checkBoard(colors, palette.name)
            listOf(false, true).forEach { darkTheme ->
                val themed = AppPreferences().toLokeTheme(palette, darkTheme).boardColors
                failures += checkBoard(themed, "${palette.name} (dark theme $darkTheme)")
            }
        }

        assertTrue(failures.take(10).joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun theBuiltInPalettesKeepTheirIndicatorsVisible() {
        val failures = BoardPalettes.builtIn.flatMap { palette ->
            checkBoard(AppPreferences().toBoardColors(palette), palette.name)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun aPaletteWhoseAccentMatchesItsDarkSquareStillMarksLegalMoves() {
        val clash = BoardPalette(
            id = "clash",
            name = "Clash",
            category = "Test",
            lightSquare = Color(0xFFF7F7F7),
            darkSquare = Color(0xFF3E6B57),
            highlight = Color(0xFFF7E57C),
            accent = Color(0xFF3E6B57),
            primary = Color(0xFF3E6B57),
        )
        val colors = AppPreferences().toBoardColors(clash)
        assertTrue(checkBoard(colors, clash.name).isEmpty())
    }

    private fun checkBoard(colors: BoardColors, label: String): List<String> {
        val failures = mutableListOf<String>()
        fun require(description: String, square: Color, painted: Color) {
            val contrast = BoardIndicatorContrast.visibleContrast(painted, square)
            if (contrast < minimum) {
                failures += "$label $description contrast %.2f".format(contrast)
            }
        }
        listOf("light" to colors.lightSquare, "dark" to colors.darkSquare).forEach { (name, square) ->
            require("$name dot", square, colors.indicators.legalOn(square))
            require("$name capture ring", square, colors.indicators.captureOn(square))

            val selected = colors.selection.compositeOver(square)
            require("$name selection border", selected, colors.indicators.selectionOn(selected))

            val lastMove = colors.lastMove.compositeOver(square)
            require("$name dot on last move", lastMove, colors.indicators.legalOn(lastMove))
        }
        return failures
    }

    private fun loadShippedPalettes(): List<ThemePalette> {
        val file = paletteFile()
        return Json { ignoreUnknownKeys = true }.decodeFromString(file.readText())
    }

    private fun paletteFile(): File {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, "assets/themes/palettes.json")
            if (candidate.isFile) return candidate
            directory = directory.parentFile
        }
        throw AssertionError("assets/themes/palettes.json not found from ${System.getProperty("user.dir")}")
    }
}
