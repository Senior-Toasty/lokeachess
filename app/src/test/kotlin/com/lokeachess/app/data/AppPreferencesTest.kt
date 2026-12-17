package com.lokeachess.app.data

import org.junit.Assert.assertTrue
import org.junit.Test

class AppPreferencesTest {
    @Test
    fun premovesAreEnabledByDefault() {
        assertTrue(AppPreferences().premoves)
    }
}
