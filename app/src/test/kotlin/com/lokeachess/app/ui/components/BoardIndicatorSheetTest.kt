package com.lokeachess.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.lokeachess.app.data.AppPreferences
import com.lokeachess.app.data.BoardPalettes
import com.lokeachess.app.data.ThemePalette
import com.lokeachess.app.data.toBoardColors
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Dumps the colours the board paints for every shipped palette, so the indicators can be
 * looked at as well as asserted. `scripts/render_board_indicators.py` turns the dump into
 * `docs/board-indicators/palette-indicator-sheet.png`.
 */
class BoardIndicatorSheetTest {

    @Test
    fun dumpsEveryPaletteIndicatorColour() {
        val palettes = BoardPalettes.builtIn + BoardPalettes.fromThemePalettes(loadShippedPalettes())
        val rows = palettes.joinToString("\n") { palette ->
            val colors = AppPreferences().toBoardColors(palette)
            val light = colors.lightSquare
            val dark = colors.darkSquare
            val selectedLight = colors.selection.compositeOver(light)
            val selectedDark = colors.selection.compositeOver(dark)
            listOf(
                palette.name.replace(',', ' '),
                light.toHex(),
                dark.toHex(),
                selectedLight.toHex(),
                selectedDark.toHex(),
                colors.indicators.legalOn(light).toHex(),
                colors.indicators.legalOn(dark).toHex(),
                colors.indicators.captureOn(light).toHex(),
                colors.indicators.captureOn(dark).toHex(),
                colors.indicators.selectionOn(selectedLight).toHex(),
                colors.indicators.selectionOn(selectedDark).toHex(),
            ).joinToString(",")
        }
        val output = File("build/reports/board-indicators/indicators.csv")
        output.parentFile.mkdirs()
        output.writeText(
            "palette,light,dark,selectedLight,selectedDark,dotLight,dotDark,ringLight,ringDark," +
                "borderLight,borderDark\n$rows\n",
        )
        assertTrue("expected the shipped palette set", palettes.size > 200)
        assertTrue("the dump was not written", output.length() > 0)
    }

    private fun Color.toHex(): String {
        fun channel(value: Float): String =
            (value * 255f).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
        return "#${channel(red)}${channel(green)}${channel(blue)}${channel(alpha)}"
    }

    private fun loadShippedPalettes(): List<ThemePalette> {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, "assets/themes/palettes.json")
            if (candidate.isFile) {
                return Json { ignoreUnknownKeys = true }.decodeFromString(candidate.readText())
            }
            directory = directory.parentFile
        }
        throw AssertionError("assets/themes/palettes.json not found from ${System.getProperty("user.dir")}")
    }
}
