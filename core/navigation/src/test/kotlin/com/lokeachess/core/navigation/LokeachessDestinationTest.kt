package com.lokeachess.core.navigation

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class LokeachessDestinationTest {

    @Test
    fun foundationRouteSerializesAndDeserializesCleanly() {
        val encoded = Json.encodeToString<LokeachessDestination>(LokeachessDestination.Foundation)
        val decoded = Json.decodeFromString<LokeachessDestination>(encoded)
        assertEquals(LokeachessDestination.Foundation, decoded)
    }
}
