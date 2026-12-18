package com.lokeachess.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.app.audio.ChessSoundPlayer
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
    fun theSoundVolumeStartsAtTheSubtleDefault() {
        assertEquals(
            ChessSoundPlayer.DEFAULT_VOLUME,
            ThemePreferencesRepository(context).state.value.soundVolume,
            0.0001f,
        )
    }

    @Test
    fun theSoundVolumeSurvivesARestart() {
        ThemePreferencesRepository(context).setSoundVolume(0.35f)

        assertEquals(0.35f, ThemePreferencesRepository(context).state.value.soundVolume, 0.0001f)
    }

    @Test
    fun theSoundVolumeIsKeptInsideThePlayableRange() {
        val repository = ThemePreferencesRepository(context)

        repository.setSoundVolume(1.8f)
        assertEquals(1f, repository.state.value.soundVolume, 0.0001f)

        repository.setSoundVolume(-0.4f)
        assertEquals(0f, repository.state.value.soundVolume, 0.0001f)
    }

    @Test
    fun explosionSoundsAreOnUntilTurnedOff() {
        assertTrue(ThemePreferencesRepository(context).state.value.explosionSounds)

        ThemePreferencesRepository(context).setExplosionSounds(false)

        assertFalse(ThemePreferencesRepository(context).state.value.explosionSounds)
        assertTrue(ThemePreferencesRepository(context).state.value.moveSounds)
    }

    @Test
    fun theExplosionSwitchSurvivesARestart() {
        ThemePreferencesRepository(context).setExplosionSounds(false)

        assertFalse(ThemePreferencesRepository(context).state.value.explosionSounds)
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
