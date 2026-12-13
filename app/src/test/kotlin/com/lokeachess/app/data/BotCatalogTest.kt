package com.lokeachess.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotCatalogTest {

    @Test
    fun catalogHasEightOrderedBots() {
        assertEquals(8, BotCatalog.bots.size)
        val ratings = BotCatalog.bots.map { it.rating }
        assertEquals(ratings.sorted(), ratings)
        assertEquals(BotCatalog.bots.size, BotCatalog.bots.map { it.id }.distinct().size)
    }

    @Test
    fun everyBotHasValidEngineConfiguration() {
        BotCatalog.bots.forEach { bot ->
            val config = bot.engineConfig
            assertTrue("skill level", config.skillLevel in 0..20)
            assertTrue("depth", config.searchDepth == null || config.searchDepth in 1..64)
            assertTrue("move time", config.moveTimeMs == null || config.moveTimeMs in 20L..120_000L)
            assertTrue("threads", config.threads in 1..16)
            assertTrue("hash", config.hashMb in 1..512)
            if (config.limitStrength) {
                assertNotNull("limited bots need uciElo", config.uciElo)
                assertTrue("elo range", config.uciElo in 1320..3190)
            }
        }
    }

    @Test
    fun unknownIdsFallBackToClara() {
        assertEquals("clara", BotCatalog.byId("does-not-exist").id)
        assertEquals("clara", BotCatalog.bots[BotCatalog.indexOf("does-not-exist")].id)
    }
}
