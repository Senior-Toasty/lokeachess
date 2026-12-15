package com.lokeachess.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PaletteMigrationTest {

    @Test
    fun removedPaletteMovesToItsKeptReplacement() {
        val migrations = mapOf(
            "palette_baby_lilac" to "palette_lilac_dream",
            "palette_charcoal_noir" to "palette_iron_rail_black",
        )
        assertEquals("palette_lilac_dream", migratePaletteId("palette_baby_lilac", migrations))
        assertEquals("palette_iron_rail_black", migratePaletteId("palette_charcoal_noir", migrations))
    }

    @Test
    fun keptPaletteIsUnchanged() {
        assertEquals("mint_club", migratePaletteId("mint_club", mapOf("old" to "new")))
    }

    @Test
    fun migrationChainsAreResolvedWithoutLooping() {
        val migrations = mapOf("a" to "b", "b" to "c")
        assertEquals("c", migratePaletteId("a", migrations))
        assertEquals("b", migratePaletteId("b", mapOf("b" to "a", "a" to "b")))
    }
}
