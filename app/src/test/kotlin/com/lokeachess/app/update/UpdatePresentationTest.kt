package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePresentationTest {
    private val update = AvailableUpdate(
        versionName = "1.9",
        versionCode = 10_900,
        notes = "Notes",
        releaseUrl = "https://example.test",
        apkAsset = UpdateAsset("lokeachess-release.apk", "https://example.test/apk"),
        checksumAsset = UpdateAsset("lokeachess-release.apk.sha256", "https://example.test/sha"),
    )

    @Test
    fun everyPhaseHasAClearLabelAndAction() {
        val expected = mapOf(
            UpdatePhase.IDLE to (UpdateAction.CHECK to "Not checked yet"),
            UpdatePhase.CHECKING to (UpdateAction.NONE to "Checking GitHub Releases…"),
            UpdatePhase.UP_TO_DATE to (UpdateAction.CHECK to "Up to date"),
            UpdatePhase.AVAILABLE to (UpdateAction.DOWNLOAD to "Update available"),
            UpdatePhase.DOWNLOADING to (UpdateAction.NONE to "Downloading…"),
            UpdatePhase.READY to (UpdateAction.INSTALL to "Ready to install"),
            UpdatePhase.INSTALLING to (UpdateAction.NONE to "Installing…"),
            UpdatePhase.FAILED to (UpdateAction.CHECK to "Needs attention"),
            UpdatePhase.SKIPPED to (UpdateAction.NONE to "Skipped"),
        )
        expected.forEach { (phase, pair) ->
            val state = UpdateUiState(phase = phase, available = if (phase == UpdatePhase.AVAILABLE) update else null)
            assertEquals(pair.first, UpdatePresentation.primaryAction(state))
            assertEquals(pair.second, UpdatePresentation.statusLabel(state))
        }
    }

    @Test
    fun failedInstallPermissionAsksForSettings() {
        val state = UpdateUiState(
            phase = UpdatePhase.FAILED,
            available = update,
            installPermissionRequired = true,
        )
        assertEquals(UpdateAction.ALLOW_INSTALL, UpdatePresentation.primaryAction(state))
        assertEquals("Allow installs", UpdatePresentation.primaryLabel(state))
    }

    @Test
    fun failedDownloadOffersRetry() {
        val state = UpdateUiState(phase = UpdatePhase.FAILED, available = update)
        assertEquals(UpdateAction.RETRY, UpdatePresentation.primaryAction(state))
        assertEquals("Retry", UpdatePresentation.primaryLabel(state))
    }

    @Test
    fun skipAndNotesReflectState() {
        val available = UpdateUiState(phase = UpdatePhase.AVAILABLE, available = update)
        assertTrue(UpdatePresentation.canSkip(available))
        assertTrue(UpdatePresentation.canShowNotes(available))
        assertFalse(UpdatePresentation.canSkip(UpdateUiState(phase = UpdatePhase.DOWNLOADING, available = update)))
        assertFalse(UpdatePresentation.canShowNotes(UpdateUiState(phase = UpdatePhase.AVAILABLE)))
        assertTrue(UpdatePresentation.canUnskip(UpdateUiState(phase = UpdatePhase.SKIPPED)))
    }
}
