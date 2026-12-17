package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallSessionHygieneTest {
    private fun session(id: Int, active: Boolean = false, awaiting: Boolean = false) =
        InstallSessionSnapshot(sessionId = id, isActive = active, awaitingConfirmation = awaiting)

    @Test
    fun sessionsTheAppIsNotWaitingOnAreStale() {
        assertEquals(
            listOf(2, 3),
            InstallSessionHygiene.staleSessions(
                listOf(session(1), session(2), session(3)),
                keepSessionIds = setOf(1),
            ),
        )
    }

    @Test
    fun theSessionWaitingForConfirmationIsNeverStale() {
        assertEquals(
            listOf(5),
            InstallSessionHygiene.staleSessions(
                listOf(session(4), session(5)),
                keepSessionIds = setOf(4),
            ),
        )
    }

    @Test
    fun aSessionAndroidAskedTheUserToConfirmIsKeptEvenThoughItIsNotActive() {
        assertTrue(
            InstallSessionHygiene.staleSessions(
                listOf(session(6, active = false, awaiting = true)),
                keepSessionIds = emptySet(),
            ).isEmpty(),
        )
    }

    @Test
    fun anActiveSessionIsNeverAbandoned() {
        assertTrue(
            InstallSessionHygiene.staleSessions(
                listOf(session(7, active = true)),
                keepSessionIds = emptySet(),
            ).isEmpty(),
        )
    }

    @Test
    fun everyOwnedSessionIsStaleWhenNothingIsKept() {
        assertEquals(
            listOf(8, 9),
            InstallSessionHygiene.staleSessions(listOf(session(8), session(9)), keepSessionIds = emptySet()),
        )
    }

    @Test
    fun duplicateReportsOfOneSessionAreCleanedOnce() {
        assertEquals(
            listOf(10),
            InstallSessionHygiene.staleSessions(listOf(session(10), session(10)), keepSessionIds = emptySet()),
        )
    }

    @Test
    fun emptySessionListStaysEmpty() {
        assertTrue(InstallSessionHygiene.staleSessions(emptyList(), keepSessionIds = setOf(1)).isEmpty())
    }
}
