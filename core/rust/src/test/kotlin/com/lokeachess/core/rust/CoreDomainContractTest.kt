package com.lokeachess.core.rust

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreDomainContractTest {

    @Test
    fun capabilitiesCoverAllThreeCoreBoundaries() {
        val ids = CoreCapability.entries.map { it.id }
        assertEquals(
            listOf("chess_rules", "puzzle_processing", "game_analysis"),
            ids,
        )
    }

    @Test
    fun coreErrorVariantsPreserveContextMessages() {
        val invalid = CoreError.InvalidInput("blank token")
        val unsupported = CoreError.UnsupportedCapability("variants")
        val internal = CoreError.Internal("unexpected panic")
        val unavailable = CoreError.BridgeUnavailable("missing native lib")

        assertEquals("blank token", invalid.message)
        assertTrue(unsupported.message.contains("variants"))
        assertEquals("unexpected panic", internal.message)
        assertEquals("missing native lib", unavailable.message)
    }
}
