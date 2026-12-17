package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallSessionHygieneTest {
    @Test
    fun onlyInactiveSessionsAreStale() {
        val sessions = listOf(
            InstallSessionSnapshot(sessionId = 1, isActive = true),
            InstallSessionSnapshot(sessionId = 2, isActive = false),
            InstallSessionSnapshot(sessionId = 3, isActive = false),
        )
        assertEquals(listOf(2, 3), InstallSessionHygiene.staleSessions(sessions, keepSessionId = null))
    }

    @Test
    fun theSessionWaitingForConfirmationIsNeverStale() {
        val sessions = listOf(
            InstallSessionSnapshot(sessionId = 4, isActive = false),
            InstallSessionSnapshot(sessionId = 5, isActive = false),
        )
        assertEquals(listOf(5), InstallSessionHygiene.staleSessions(sessions, keepSessionId = 4))
    }

    @Test
    fun nothingIsStaleWhenAllSessionsAreActive() {
        val sessions = listOf(
            InstallSessionSnapshot(sessionId = 1, isActive = true),
            InstallSessionSnapshot(sessionId = 2, isActive = true),
        )
        assertTrue(InstallSessionHygiene.staleSessions(sessions, keepSessionId = null).isEmpty())
    }

    @Test
    fun emptySessionListStaysEmpty() {
        assertTrue(InstallSessionHygiene.staleSessions(emptyList(), keepSessionId = 1).isEmpty())
    }
}
