package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallStatusMessagesTest {
    @Test
    fun everyInstallerStatusMapsToAKind() {
        val expected = mapOf(
            InstallStatusMessages.STATUS_PENDING_USER_ACTION to InstallStatusKind.PENDING_CONFIRMATION,
            InstallStatusMessages.STATUS_SUCCESS to InstallStatusKind.SUCCESS,
            InstallStatusMessages.STATUS_FAILURE to InstallStatusKind.FAILED,
            InstallStatusMessages.STATUS_FAILURE_BLOCKED to InstallStatusKind.BLOCKED,
            InstallStatusMessages.STATUS_FAILURE_ABORTED to InstallStatusKind.CANCELLED,
            InstallStatusMessages.STATUS_FAILURE_INVALID to InstallStatusKind.INVALID,
            InstallStatusMessages.STATUS_FAILURE_CONFLICT to InstallStatusKind.CONFLICT,
            InstallStatusMessages.STATUS_FAILURE_STORAGE to InstallStatusKind.STORAGE,
            InstallStatusMessages.STATUS_FAILURE_INCOMPATIBLE to InstallStatusKind.INCOMPATIBLE,
            99 to InstallStatusKind.UNKNOWN,
        )
        expected.forEach { (status, kind) ->
            assertEquals(status.toString(), kind, InstallStatusMessages.kindOf(status))
        }
    }

    @Test
    fun eachKindHasAPlainSentence() {
        InstallStatusKind.entries.forEach { kind ->
            val message = InstallStatusMessages.message(kind)
            assertTrue(message.isNotBlank())
            assertFalse("$kind must not leak a raw status", message.contains("INSTALL_FAILED"))
        }
        assertEquals(
            "You cancelled the update.",
            InstallStatusMessages.message(InstallStatusKind.CANCELLED),
        )
        assertEquals(
            "There is not enough free space to install the update.",
            InstallStatusMessages.message(InstallStatusKind.STORAGE),
        )
    }

    @Test
    fun cancellationIsNotAnError() {
        val cancelled = InstallStatusMessages.report(
            InstallStatusMessages.STATUS_FAILURE_ABORTED,
            "INSTALL_FAILED_ABORTED: User rejected permissions",
        )
        assertTrue(cancelled.isCancellation)
        assertFalse(cancelled.isError)
        assertEquals("You cancelled the update.", cancelled.message)
        assertFalse(
            InstallStatusMessages.report(InstallStatusMessages.STATUS_SUCCESS, null).isError,
        )
        assertTrue(
            InstallStatusMessages.report(InstallStatusMessages.STATUS_FAILURE_STORAGE, null).isError,
        )
    }

    @Test
    fun aDestroyedSessionIsAnErrorAndNotACancellation() {
        listOf(
            "INSTALL_FAILED_ABORTED: Session was abandoned",
            "INSTALL_FAILED_INTERNAL_ERROR: Session destroyed",
        ).forEach { raw ->
            val report = InstallStatusMessages.report(InstallStatusMessages.STATUS_FAILURE, raw)
            assertEquals(raw, InstallStatusKind.SESSION_DESTROYED, report.kind)
            assertTrue(raw, report.isError)
            assertFalse(raw, report.isCancellation)
            assertTrue(raw, report.message.contains("closed the install session"))
            assertTrue(raw, report.details!!.endsWith(raw))
        }
        assertEquals(
            InstallStatusKind.SESSION_DESTROYED,
            InstallStatusMessages.kindOf(InstallStatusMessages.STATUS_FAILURE_ABORTED, "Session destroyed"),
        )
    }

    @Test
    fun detailsKeepTheRawStatusAndMessage() {
        assertEquals(
            "INSTALL_FAILED_ABORTED (status 3) · Session was abandoned",
            InstallStatusMessages.details(InstallStatusMessages.STATUS_FAILURE_ABORTED, "Session was abandoned"),
        )
        assertEquals(
            "INSTALL_FAILED_INSUFFICIENT_STORAGE (status 6)",
            InstallStatusMessages.details(InstallStatusMessages.STATUS_FAILURE_STORAGE, "  "),
        )
        assertEquals(
            "STATUS_42 (status 42) · odd",
            InstallStatusMessages.details(42, "odd"),
        )
    }

    @Test
    fun reportsCarryMessageAndDetails() {
        val report = InstallStatusMessages.report(
            InstallStatusMessages.STATUS_FAILURE_CONFLICT,
            "INSTALL_FAILED_CONFLICTING_PROVIDER",
        )
        assertEquals(InstallStatusKind.CONFLICT, report.kind)
        assertEquals("The update does not match the installed app, so Android refused it.", report.message)
        assertEquals(
            "INSTALL_FAILED_CONFLICTING_PROVIDER (status 5) · INSTALL_FAILED_CONFLICTING_PROVIDER",
            report.details,
        )
    }
}
