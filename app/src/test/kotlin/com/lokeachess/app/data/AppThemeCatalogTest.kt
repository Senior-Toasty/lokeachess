package com.lokeachess.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeCatalogTest {

    @Test
    fun pieceSetsAreUniqueAndCarryLicensingMetadata() {
        val sets = PieceSetCatalog.builtIn
        assertTrue(sets.size >= 6)
        assertEquals(sets.size, sets.map { it.id }.toSet().size)
        assertEquals(sets.size, sets.map { it.style }.toSet().size)
        assertTrue(sets.all { it.license.isNotBlank() && it.attribution.isNotBlank() })
        assertEquals(sets.first(), PieceSetCatalog.default)
        assertEquals(PieceSetCatalog.default, PieceSetCatalog.byId("missing"))
    }

    @Test
    fun buildsCompleteLightAndDarkThemeFromPalette() {
        val palette = BoardPalettes.builtIn.first()
        val preferences = AppPreferences(themeId = palette.id)
        val light = preferences.toLokeTheme(palette, darkTheme = false)
        val dark = preferences.toLokeTheme(palette, darkTheme = true)

        assertEquals(palette.id, light.id)
        assertEquals(palette.name, light.name)
        assertEquals(palette.primary, light.colorScheme.primary)
        assertEquals(palette.accent, light.boardColors.highlight)
        assertNotEquals(light.colorScheme.background, light.colorScheme.surfaceContainerLowest)
        assertTrue(light.colorScheme.onBackground != light.colorScheme.background)
        assertEquals(dark.id, palette.id)
        assertTrue(dark.isDark)
        assertNotEquals(light.colorScheme.background, dark.colorScheme.background)
    }

    @Test
    fun legacyPalettePreferenceFallsBackToThemeId() {
        val preferences = AppPreferences(themeId = "sky_mist")
        assertEquals("sky_mist", preferences.boardPaletteId)
        assertEquals(PieceStyle.MINIMAL, preferences.pieceStyle)
    }
}
