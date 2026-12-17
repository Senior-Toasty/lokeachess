package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallSessionHygieneTest {
    @Test
    fun sessionsTheAppIsNotWaitingOnAreStale() {
        assertEquals(
            listOf(2, 3),
            InstallSessionHygiene.staleSessions(listOf(1, 2, 3), keepSessionIds = setOf(1)),
        )
    }

    @Test
    fun theSessionWaitingForConfirmationIsNeverStale() {
        assertEquals(
            listOf(5),
            InstallSessionHygiene.staleSessions(listOf(4, 5), keepSessionIds = setOf(4)),
        )
    }

    @Test
    fun aFreshlyCreatedSessionIsKeptWithTheWaitingOne() {
        assertTrue(
            InstallSessionHygiene.staleSessions(listOf(6, 7), keepSessionIds = setOf(6, 7)).isEmpty(),
        )
    }

    @Test
    fun everyOwnedSessionIsStaleWhenNothingIsKept() {
        assertEquals(listOf(8, 9), InstallSessionHygiene.staleSessions(listOf(8, 9), keepSessionIds = emptySet()))
    }

    @Test
    fun emptySessionListStaysEmpty() {
        assertTrue(InstallSessionHygiene.staleSessions(emptyList(), keepSessionIds = setOf(1)).isEmpty())
    }
}
