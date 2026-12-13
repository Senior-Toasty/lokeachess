package com.lokeachess.app.navigation

import com.lokeachess.core.navigation.LokeachessDestination
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class LokeachessDestinationTest {

    private val json = Json

    @Test
    fun everyDestinationRoundTrips() {
        val destinations = listOf(
            LokeachessDestination.Foundation,
            LokeachessDestination.Home,
            LokeachessDestination.Play,
            LokeachessDestination.Puzzles,
            LokeachessDestination.Analyse,
            LokeachessDestination.More,
            LokeachessDestination.Game,
            LokeachessDestination.OverTheBoard,
            LokeachessDestination.ChessClock,
            LokeachessDestination.Openings,
        )
        destinations.forEach { destination ->
            val encoded = json.encodeToString(LokeachessDestination.serializer(), destination)
            val decoded = json.decodeFromString(LokeachessDestination.serializer(), encoded)
            assertEquals(destination, decoded)
        }
    }
}
