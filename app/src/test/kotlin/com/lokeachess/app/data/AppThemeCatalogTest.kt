package com.lokeachess.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeCatalogTest {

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
    fun obsoletePieceStylePreferencesAreNotPartOfAppPreferences() {
        val preferenceFields = AppPreferences::class.java.declaredFields.map { it.name.lowercase() }
        assertTrue(preferenceFields.none { it.contains("piece") })
    }

    @Test
    fun legacyPalettePreferenceFallsBackToThemeId() {
        val preferences = AppPreferences(themeId = "sky_mist")
        assertEquals("sky_mist", preferences.boardPaletteId)
        assertTrue(preferences.showCoordinates)
    }
}
