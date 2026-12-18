package com.lokeachess.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessSoundPlayerTest {

    private val backend = RecordingBackend()
    private var now = 1_000L
    private val player = ChessSoundPlayer(backend) { now }

    @Test
    fun aSoundReachesTheBackendAtTheConfiguredVolume() {
        player.configure(enabled = true, volume = 0.4f)

        assertTrue(player.play(ChessSound.CAPTURE))

        assertEquals(listOf(ChessSound.CAPTURE to 0.4f), backend.played)
    }

    @Test
    fun theDefaultVolumeIsSubtle() {
        player.configure(enabled = true, volume = ChessSoundPlayer.DEFAULT_VOLUME)

        player.play(ChessSound.MOVE)

        assertEquals(ChessSoundPlayer.DEFAULT_VOLUME, backend.played.single().second, 0.0001f)
        assertTrue(ChessSoundPlayer.DEFAULT_VOLUME < 1f)
    }

    @Test
    fun turningSoundsOffKeepsTheBackendQuiet() {
        player.configure(enabled = false, volume = 0.7f)

        assertFalse(player.play(ChessSound.CHECK))

        assertTrue(backend.played.isEmpty())
    }

    @Test
    fun aZeroVolumeIsMuted() {
        player.configure(enabled = true, volume = 0f)

        assertFalse(player.play(ChessSound.MOVE))

        assertTrue(backend.played.isEmpty())
    }

    @Test
    fun theVolumeIsClampedToThePlayableRange() {
        player.configure(enabled = true, volume = 4.5f)
        player.play(ChessSound.MOVE)
        now += 100
        player.configure(enabled = true, volume = -2f)
        assertFalse(player.play(ChessSound.MOVE))

        assertEquals(1f, backend.played.single().second, 0.0001f)
    }

    @Test
    fun aPausedPlayerStaysSilentUntilTheAppComesBack() {
        player.configure(enabled = true, volume = 0.7f)
        player.pause()

        assertFalse(player.play(ChessSound.MOVE))
        assertEquals(1, backend.pauseCalls)

        player.resume()
        now += 100

        assertTrue(player.play(ChessSound.MOVE))
        assertEquals(1, backend.resumeCalls)
    }

    @Test
    fun theSameSoundCannotStackUpWithinTheWindow() {
        player.configure(enabled = true, volume = 0.7f)

        assertTrue(player.play(ChessSound.MOVE))
        now += 5
        assertFalse(player.play(ChessSound.MOVE))
        now += 40
        assertTrue(player.play(ChessSound.MOVE))

        assertEquals(2, backend.played.size)
    }

    @Test
    fun differentSoundsAreIndependent() {
        player.configure(enabled = true, volume = 0.7f)

        assertTrue(player.play(ChessSound.MOVE))
        assertTrue(player.play(ChessSound.CHECK))

        assertEquals(listOf(ChessSound.MOVE, ChessSound.CHECK), backend.played.map { it.first })
    }

    @Test
    fun anExplosionPlaysTheExplosionSample() {
        player.configure(enabled = true, volume = 0.7f, explosionSounds = true)

        assertTrue(player.play(ChessSound.EXPLOSION))

        assertEquals(ChessSound.EXPLOSION, backend.played.single().first)
    }

    @Test
    fun turningExplosionsOffFallsBackToTheCaptureClick() {
        player.configure(enabled = true, volume = 0.7f, explosionSounds = false)

        assertTrue(player.play(ChessSound.EXPLOSION))

        assertEquals(ChessSound.CAPTURE, backend.played.single().first)
    }

    @Test
    fun turningExplosionsOffLeavesEveryOtherSoundAlone() {
        player.configure(enabled = true, volume = 0.7f, explosionSounds = false)

        player.play(ChessSound.CHECK)

        assertEquals(ChessSound.CHECK, backend.played.single().first)
    }

    @Test
    fun anExplosionIsHeldBackLongerThanAMove() {
        player.configure(enabled = true, volume = 0.7f)
        assertTrue(player.play(ChessSound.EXPLOSION))

        now += 60
        assertFalse("a second blast would sit on top of the first", player.play(ChessSound.EXPLOSION))
        now += 80
        assertTrue(player.play(ChessSound.EXPLOSION))

        assertEquals(2, backend.played.size)
    }

    @Test
    fun aMoveIsNotHeldBackByTheExplosionWindow() {
        player.configure(enabled = true, volume = 0.7f)
        player.play(ChessSound.EXPLOSION)

        now += 40

        assertTrue(player.play(ChessSound.MOVE))
    }

    @Test
    fun releaseIsForwardedOnce() {
        player.release()

        assertEquals(1, backend.releaseCalls)
    }

    private class RecordingBackend : ChessSoundBackend {
        val played = mutableListOf<Pair<ChessSound, Float>>()
        var pauseCalls = 0
        var resumeCalls = 0
        var releaseCalls = 0

        override fun play(sound: ChessSound, volume: Float) {
            played += sound to volume
        }

        override fun pause() {
            pauseCalls++
        }

        override fun resume() {
            resumeCalls++
        }

        override fun release() {
            releaseCalls++
        }
    }
}
