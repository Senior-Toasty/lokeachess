package com.lokeachess.app.update

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateInstallerTest {
    private lateinit var context: Context

    private val update = AvailableUpdate(
        versionName = "1.9.5",
        versionCode = 10_905,
        notes = "Notes",
        releaseUrl = "https://example.test/releases/1.9.5",
        apkAsset = UpdateAsset("lokeachess-release.apk", "https://example.test/app.apk"),
    )

    private class RecordingContext(base: Context) : ContextWrapper(base) {
        var blockActivityStarts = false
        var startedIntent: Intent? = null

        override fun startActivity(intent: Intent) {
            if (blockActivityStarts) throw SecurityException("Background activity launch blocked")
            startedIntent = intent
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("lokeachess_updates", Context.MODE_PRIVATE).edit().clear().commit()
        UpdateNotifications.ensureChannels(context)
    }

    private val installer: PackageInstaller
        get() = context.packageManager.packageInstaller

    private fun createSession(): Int = installer.createSession(
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL),
    )

    private fun pendingIntent(sessionId: Int, confirm: Intent?): Intent =
        Intent(UpdateInstaller.ACTION_INSTALL_RESULT).apply {
            putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)
            putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
            confirm?.let { putExtra(Intent.EXTRA_INTENT, it) }
            putExtra("version_code", update.versionCode)
        }

    private fun resultIntent(sessionId: Int, status: Int, message: String? = null): Intent =
        Intent(UpdateInstaller.ACTION_INSTALL_RESULT).apply {
            putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)
            putExtra(PackageInstaller.EXTRA_STATUS, status)
            message?.let { putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, it) }
            putExtra("version_code", update.versionCode)
        }

    private fun notifications(): List<Notification> {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return Shadows.shadowOf(manager).activeNotifications.map { it.notification }
    }

    @Test
    fun pendingConfirmationInTheBackgroundKeepsTheSessionAndPostsANotification() {
        val sessionId = createSession()
        val recording = RecordingContext(context).apply { blockActivityStarts = true }

        UpdateInstaller.onResult(
            recording,
            pendingIntent(sessionId, Intent(Intent.ACTION_VIEW)),
            isAppVisible = { false },
        )

        assertTrue(
            "Session must stay pending",
            installer.mySessions.any { it.sessionId == sessionId },
        )
        assertNull("No activity may be started from the background", recording.startedIntent)
        assertEquals(UpdatePreferences(context).pendingSessionId, sessionId)
        val result = UpdateInstaller.results.value
        assertNotNull(result)
        assertEquals(UpdateInstaller.STATE_PENDING_USER_ACTION, result?.state)
        assertEquals(
            "Android is waiting for you to confirm the install.",
            result?.message,
        )
        val confirmation = notifications().firstOrNull { it.extras.getString(Notification.EXTRA_TITLE) == "Tap to confirm the update" }
        assertNotNull("A tap-to-confirm notification is posted", confirmation)
    }

    @Test
    fun pendingConfirmationInTheForegroundOpensTheSystemScreen() {
        val sessionId = createSession()
        val recording = RecordingContext(context)
        val confirm = Intent(Intent.ACTION_VIEW).setPackage("com.example.installer")

        UpdateInstaller.onResult(recording, pendingIntent(sessionId, confirm), isAppVisible = { true })

        assertNotNull(recording.startedIntent)
        assertTrue(installer.mySessions.any { it.sessionId == sessionId })
    }

    @Test
    fun cancelledResultIsReportedCalmlyInsteadOfAnError() {
        val sessionId = createSession()

        UpdateInstaller.onResult(
            context,
            resultIntent(
                sessionId,
                PackageInstaller.STATUS_FAILURE_ABORTED,
                "INSTALL_FAILED_ABORTED: User rejected permissions",
            ),
            isAppVisible = { true },
        )

        val result = UpdateInstaller.results.value
        assertEquals(UpdateInstaller.STATE_CANCELLED, result?.state)
        assertEquals("You cancelled the update.", result?.message)
        assertEquals(
            "INSTALL_FAILED_ABORTED (status 3) · INSTALL_FAILED_ABORTED: User rejected permissions",
            result?.details,
        )
        assertEquals(0, UpdatePreferences(context).pendingSessionId)
    }

    @Test
    fun installErrorsCarryAPlainMessageAndTheRawStatus() {
        val sessionId = createSession()

        UpdateInstaller.onResult(
            context,
            resultIntent(sessionId, PackageInstaller.STATUS_FAILURE_STORAGE),
            isAppVisible = { true },
        )

        val result = UpdateInstaller.results.value
        assertEquals(UpdateInstaller.STATE_FAILURE, result?.state)
        assertEquals("There is not enough free space to install the update.", result?.message)
        assertTrue(result?.details?.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE (status 6)") == true)
    }

    @Test
    fun noSessionIsCreatedWhileTheAppIsInTheBackground() {
        val file = File(context.cacheDir, "lokeachess-1.9.5.apk").apply { writeBytes(byteArrayOf(1)) }
        val before = installer.mySessions.size

        val outcome = UpdateInstaller.install(context, file, update, isAppVisible = { false })

        assertEquals(InstallOutcome.Backgrounded, outcome)
        assertEquals(before, installer.mySessions.size)
    }

    // Robolectric reports every install session as active, so the "abandon a dead leftover"
    // branch of the cleanup is covered by InstallSessionHygieneTest. These tests pin the part
    // that matters on a device: a session Android still holds survives a new install.

    @Test
    fun anActiveSessionIsNeverAbandonedByANewInstall() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        val running = createSession()
        Shadows.shadowOf(installer).setSessionActiveState(running, true)
        val file = File(context.cacheDir, "lokeachess-1.9.5.apk").apply { writeBytes(byteArrayOf(1)) }

        val outcome = UpdateInstaller.install(context, file, update, isAppVisible = { true })

        assertEquals(InstallOutcome.Started, outcome)
        assertTrue(
            "A session Android is still working on must survive a new install",
            installer.mySessions.any { it.sessionId == running },
        )
    }

    @Test
    fun everyOwnedSessionIsKeptWhileOneWaitsForConfirmation() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        val waiting = createSession()
        val other = createSession()
        UpdatePreferences(context).pendingSessionId = waiting
        val file = File(context.cacheDir, "lokeachess-1.9.5.apk").apply { writeBytes(byteArrayOf(1)) }

        val outcome = UpdateInstaller.install(context, file, update, isAppVisible = { true })

        assertEquals(InstallOutcome.AwaitingConfirmation, outcome)
        assertTrue(installer.mySessions.any { it.sessionId == waiting })
        assertTrue(installer.mySessions.any { it.sessionId == other })
    }

    @Test
    fun installDoesNotTouchASessionThatIsStillWaitingForTheUser() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        val waiting = createSession()
        UpdatePreferences(context).apply {
            pendingSessionId = waiting
            pendingConfirmUri = Intent(Intent.ACTION_VIEW).toUri(Intent.URI_INTENT_SCHEME)
        }
        val file = File(context.cacheDir, "lokeachess-1.9.5.apk").apply { writeBytes(byteArrayOf(1)) }

        val outcome = UpdateInstaller.install(context, file, update, isAppVisible = { true })

        assertEquals(InstallOutcome.Started, outcome)
        assertTrue(
            "The session waiting for confirmation must be resumed, not abandoned",
            installer.mySessions.any { it.sessionId == waiting },
        )
    }

    @Test
    fun resumeReopensTheStoredConfirmationWhileTheSessionLives() {
        val sessionId = createSession()
        val preferences = UpdatePreferences(context)
        preferences.pendingSessionId = sessionId
        preferences.pendingConfirmUri =
            Intent(Intent.ACTION_VIEW).setPackage("com.example.installer").toUri(Intent.URI_INTENT_SCHEME)
        val recording = RecordingContext(context)

        assertEquals(
            ConfirmationResume.OPENED,
            UpdateInstaller.resumePendingConfirmation(recording, isAppVisible = { true }),
        )
        assertEquals("com.example.installer", recording.startedIntent?.`package`)
    }

    @Test
    fun resumeDropsASessionThatNoLongerExists() {
        val preferences = UpdatePreferences(context)
        preferences.pendingSessionId = 999
        preferences.pendingConfirmUri = "intent:#Intent;action=android.intent.action.VIEW;end"

        assertEquals(
            ConfirmationResume.GONE,
            UpdateInstaller.resumePendingConfirmation(context, isAppVisible = { true }),
        )
        assertEquals(0, preferences.pendingSessionId)
    }

    @Test
    fun theConfirmationIntentIsReadFromThePlatformExtra() {
        val sessionId = createSession()
        val confirm = Intent(Intent.ACTION_VIEW).setPackage("com.example.installer")

        UpdateInstaller.onResult(context, pendingIntent(sessionId, confirm), isAppVisible = { false })

        val stored = UpdatePreferences(context).pendingConfirmUri
        assertNotNull("The confirmation intent Android sent must be kept", stored)
        assertTrue(stored!!.contains("com.example.installer"))
    }

    @Test
    fun anAwaitingSessionIsKeptWhenTheConfirmationCannotBeReopened() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        val waiting = createSession()
        UpdatePreferences(context).apply {
            pendingSessionId = waiting
            pendingConfirmUri = null
        }
        val before = installer.mySessions.size
        val file = File(context.cacheDir, "lokeachess-1.9.5.apk").apply { writeBytes(byteArrayOf(1)) }

        val outcome = UpdateInstaller.install(context, file, update, isAppVisible = { true })

        assertEquals(InstallOutcome.AwaitingConfirmation, outcome)
        assertTrue(
            "The session must stay alive",
            installer.mySessions.any { it.sessionId == waiting },
        )
        assertEquals("No second session is created", before, installer.mySessions.size)
        assertEquals(waiting, UpdatePreferences(context).pendingSessionId)
    }

    @Test
    fun restartResumesTheSessionAndroidStillHoldsInsteadOfAbandoningIt() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        val waiting = createSession()
        UpdatePreferences(context).apply {
            pendingSessionId = waiting
            pendingConfirmUri = null
        }
        val before = installer.mySessions.size
        val file = File(context.cacheDir, "lokeachess-1.9.5.apk").apply { writeBytes(byteArrayOf(1)) }

        val outcome = UpdateInstaller.restartInstall(context, file, update, isAppVisible = { true })

        assertEquals(InstallOutcome.AwaitingConfirmation, outcome)
        assertTrue(
            "A session Android still holds must never be abandoned",
            installer.mySessions.any { it.sessionId == waiting },
        )
        assertEquals("No second session is created", before, installer.mySessions.size)
        assertEquals(waiting, UpdatePreferences(context).pendingSessionId)
    }

    @Test
    fun restartStartsAFreshSessionWhenTheOldOneIsGone() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        UpdatePreferences(context).apply {
            pendingSessionId = 4_242
            pendingConfirmUri = null
        }
        val file = File(context.cacheDir, "lokeachess-1.9.5.apk").apply { writeBytes(byteArrayOf(1)) }

        val outcome = UpdateInstaller.restartInstall(context, file, update, isAppVisible = { true })

        assertEquals(InstallOutcome.Started, outcome)
        assertEquals("The finished session is retired", 4_242, UpdatePreferences(context).supersededSessionId)
        val sessions = installer.mySessions.map { it.sessionId }
        assertEquals("Exactly one session is committed", 1, sessions.size)
        assertTrue(sessions.single() != 4_242)
        assertEquals(sessions.single(), UpdatePreferences(context).pendingSessionId)
    }

    @Test
    fun aDestroyedSessionIsReportedAsAFailureAndNotAsACancel() {
        val sessionId = createSession()
        UpdatePreferences(context).pendingSessionId = sessionId

        UpdateInstaller.onResult(
            context,
            resultIntent(sessionId, PackageInstaller.STATUS_FAILURE, "INSTALL_FAILED_INTERNAL_ERROR: Session destroyed"),
            isAppVisible = { true },
        )

        val result = UpdateInstaller.results.value!!
        assertEquals(UpdateInstaller.STATE_FAILURE, result.state)
        assertTrue(result.message!!.contains("closed the install session"))
        assertTrue(result.details!!.contains("Session destroyed"))
    }

    @Test
    fun resultsForASupersededSessionAreIgnored() {
        val old = createSession()
        val before = UpdateInstaller.results.value
        UpdatePreferences(context).apply {
            supersededSessionId = old
            pendingSessionId = 0
        }

        UpdateInstaller.onResult(
            context,
            resultIntent(old, PackageInstaller.STATUS_FAILURE_ABORTED, "INSTALL_FAILED_ABORTED: Session was abandoned"),
            isAppVisible = { true },
        )

        assertSame("A replaced session must not report an error", before, UpdateInstaller.results.value)
        assertEquals(0, UpdatePreferences(context).supersededSessionId)
    }
}
