package com.lokeachess.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The repertoire tables arrive in version 4. The migration must add them without touching the
 * games already on the device, and Room's own schema check must accept the result.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepertoireMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LokeachessDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun theVersionFourMigrationKeepsGamesAndAddsTheRepertoireTables() {
        val name = "repertoire-migration-${System.nanoTime()}.db"
        val v3 = helper.createDatabase(name, 3)
        v3.execSQL(
            "INSERT INTO games (id, white_player_name, black_player_name, initial_fen, current_fen, " +
                "current_ply, status, winner_side, draw_reason, variant, difficulty_level, " +
                "time_control_base_ms, time_control_increment_ms, white_remaining_ms, " +
                "black_remaining_ms, active_clock_side, is_clock_running, created_at_epoch_ms, " +
                "updated_at_epoch_ms) VALUES " +
                "('kept-game', 'Alice', 'Bob', 'start', 'start', 0, 'ONGOING', NULL, NULL, " +
                "'STANDARD', 4, 300000, 3000, 300000, 300000, 'WHITE', 0, 1000, 2000)",
        )
        v3.close()

        val migrated = helper.runMigrationsAndValidate(
            name,
            4,
            true,
            LokeachessMigrations.MIGRATION_3_4,
        )

        migrated.query("SELECT white_player_name FROM games WHERE id = 'kept-game'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Alice", cursor.getString(0))
        }
        for (table in listOf("repertoires", "repertoire_entries", "repertoire_study_events")) {
            migrated.query("SELECT COUNT(*) FROM $table").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
        migrated.query("PRAGMA index_list(`repertoire_entries`)").use { cursor ->
            val names = buildList {
                while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
            assertTrue(names.contains("index_repertoire_entries_repertoire_id_uci"))
            assertTrue(names.contains("index_repertoire_entries_pos_key"))
        }
        migrated.close()
    }

    @Test
    fun everyMigrationIsRegistered() {
        assertEquals(
            listOf(1 to 2, 2 to 3, 3 to 4),
            LokeachessMigrations.ALL.map { it.startVersion to it.endVersion },
        )
    }
}
