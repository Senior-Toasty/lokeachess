package com.lokeachess.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.game.PremoveMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppPreferencesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun premovesAreEnabledByDefault() {
        assertTrue(AppPreferences().premoves)
        assertEquals(PremoveMode.ONE, AppPreferences().premoveMode)
    }

    @Test
    fun thePremoveModeSurvivesARestart() {
        ThemePreferencesRepository(context).setPremoveMode(PremoveMode.MULTIPLE)

        val reloaded = ThemePreferencesRepository(context)

        assertEquals(PremoveMode.MULTIPLE, reloaded.state.value.premoveMode)
        assertTrue(reloaded.state.value.premoves)
    }

    @Test
    fun turningPremovesOffKeepsTheChoice() {
        val repository = ThemePreferencesRepository(context)

        repository.setPremoves(false)

        assertEquals(PremoveMode.OFF, repository.state.value.premoveMode)
        assertFalse(repository.state.value.premoves)
    }

    @Test
    fun aBuildThatOnlyStoredTheSwitchStillReadsItsValue() {
        context.getSharedPreferences("lokeachess_preferences", Context.MODE_PRIVATE)
            .edit()
            .remove("premove_mode")
            .putBoolean("premoves", false)
            .commit()

        val repository = ThemePreferencesRepository(context)

        assertEquals(PremoveMode.OFF, repository.state.value.premoveMode)
    }

    @Test
    fun anOldInstallWithPremovesOnKeepsOnePremove() {
        context.getSharedPreferences("lokeachess_preferences", Context.MODE_PRIVATE)
            .edit()
            .remove("premove_mode")
            .putBoolean("premoves", true)
            .commit()

        val repository = ThemePreferencesRepository(context)

        assertEquals(PremoveMode.ONE, repository.state.value.premoveMode)
    }
}
