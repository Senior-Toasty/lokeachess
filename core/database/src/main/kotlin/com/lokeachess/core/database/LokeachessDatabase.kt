package com.lokeachess.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lokeachess.core.database.dao.GameDao
import com.lokeachess.core.database.entity.GameEntity
import com.lokeachess.core.database.entity.GameSettingsEntity
import com.lokeachess.core.database.entity.MoveEntity
import com.lokeachess.core.database.repertoire.RepertoireDao
import com.lokeachess.core.database.repertoire.RepertoireEntity
import com.lokeachess.core.database.repertoire.RepertoireEntryEntity
import com.lokeachess.core.database.repertoire.RepertoireStudyEventEntity
import com.lokeachess.core.database.repertoire.RoomRepertoireStore

@Database(
    entities = [
        GameEntity::class,
        MoveEntity::class,
        GameSettingsEntity::class,
        RepertoireEntity::class,
        RepertoireEntryEntity::class,
        RepertoireStudyEventEntity::class,
    ],
    version = LokeachessDatabase.VERSION,
    exportSchema = true,
)
abstract class LokeachessDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    abstract fun repertoireDao(): RepertoireDao

    companion object {
        /** The schema version; the migration tests read it so a bump updates them too. */
        const val VERSION = 4
    }
}

/**
 * Registry of explicit non-destructive database migrations.
 * Destructive fallback is intentionally disallowed so user games and clocks are preserved.
 */
object LokeachessMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE games ADD COLUMN variant TEXT NOT NULL DEFAULT 'STANDARD'")
            db.execSQL("ALTER TABLE games ADD COLUMN difficulty_level INTEGER NOT NULL DEFAULT 4")
            db.execSQL("ALTER TABLE games ADD COLUMN draw_offer_by TEXT")
            db.execSQL("ALTER TABLE moves ADD COLUMN is_drop INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE game_settings ADD COLUMN default_variant TEXT NOT NULL DEFAULT 'STANDARD'")
            db.execSQL("ALTER TABLE game_settings ADD COLUMN default_difficulty_level INTEGER NOT NULL DEFAULT 4")
            db.execSQL("ALTER TABLE game_settings ADD COLUMN board_orientation_mode TEXT NOT NULL DEFAULT 'AUTO_TURN'")
            db.execSQL("ALTER TABLE game_settings ADD COLUMN manual_board_orientation TEXT NOT NULL DEFAULT 'WHITE'")
            db.execSQL("ALTER TABLE game_settings ADD COLUMN symmetric_piece_orientation INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * Fog of War was cancelled and its variant was removed. Saved Fog of War games keep
     * every row (cards, clocks, moves), but are tagged as retired so the loader skips them
     * instead of replaying fog moves as standard chess. The default variant setting falls
     * back to Standard for the same reason.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "UPDATE games SET variant = 'FOG_OF_WAR_RETIRED' " +
                    "WHERE variant IN ('FOG_OF_WAR', 'FOGOFWAR')",
            )
            db.execSQL(
                "UPDATE game_settings SET default_variant = 'STANDARD' " +
                    "WHERE default_variant IN ('FOG_OF_WAR', 'FOGOFWAR')",
            )
        }
    }

    /**
     * Personal repertoires are new tables, so nothing existing is rewritten. The foreign keys
     * cascade: deleting a repertoire takes its lines with it, and deleting a line takes its study
     * history. `(repertoire_id, uci)` is unique, which is the duplicate guard at the storage layer.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `repertoires` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `name_key` TEXT NOT NULL,
                    `color` TEXT NOT NULL,
                    `category` TEXT,
                    `description` TEXT,
                    `is_default` INTEGER NOT NULL,
                    `created_at_epoch_ms` INTEGER NOT NULL,
                    `updated_at_epoch_ms` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_repertoires_name_key` " +
                    "ON `repertoires` (`name_key`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_repertoires_color` ON `repertoires` (`color`)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `repertoire_entries` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `repertoire_id` INTEGER NOT NULL,
                    `kind` TEXT NOT NULL,
                    `opening_id` INTEGER,
                    `eco` TEXT,
                    `name` TEXT NOT NULL,
                    `initial_fen` TEXT,
                    `uci` TEXT NOT NULL,
                    `pos_key` TEXT NOT NULL,
                    `parent_key` TEXT NOT NULL,
                    `notes` TEXT,
                    `labels` TEXT NOT NULL,
                    `is_favourite` INTEGER NOT NULL,
                    `study_state` TEXT NOT NULL,
                    `studied_count` INTEGER NOT NULL,
                    `last_studied_at_epoch_ms` INTEGER,
                    `created_at_epoch_ms` INTEGER NOT NULL,
                    `updated_at_epoch_ms` INTEGER NOT NULL,
                    FOREIGN KEY(`repertoire_id`) REFERENCES `repertoires`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_repertoire_entries_repertoire_id_uci` " +
                    "ON `repertoire_entries` (`repertoire_id`, `uci`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_repertoire_entries_repertoire_id` " +
                    "ON `repertoire_entries` (`repertoire_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_repertoire_entries_pos_key` " +
                    "ON `repertoire_entries` (`pos_key`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_repertoire_entries_repertoire_id_is_favourite` " +
                    "ON `repertoire_entries` (`repertoire_id`, `is_favourite`)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `repertoire_study_events` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `entry_id` INTEGER NOT NULL,
                    `repertoire_id` INTEGER NOT NULL,
                    `state` TEXT NOT NULL,
                    `at_epoch_ms` INTEGER NOT NULL,
                    FOREIGN KEY(`entry_id`) REFERENCES `repertoire_entries`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`repertoire_id`) REFERENCES `repertoires`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_repertoire_study_events_entry_id` " +
                    "ON `repertoire_study_events` (`entry_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_repertoire_study_events_repertoire_id_at_epoch_ms` " +
                    "ON `repertoire_study_events` (`repertoire_id`, `at_epoch_ms`)",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
}

object LokeachessDatabaseFactory {
    const val DEFAULT_DATABASE_NAME = "lokeachess_games.db"

    fun build(
        context: Context,
        databaseName: String = DEFAULT_DATABASE_NAME,
    ): LokeachessDatabase =
        Room.databaseBuilder(
            context.applicationContext,
            LokeachessDatabase::class.java,
            databaseName,
        )
            .addMigrations(*LokeachessMigrations.ALL)
            .build()

    fun createPersistenceStore(
        context: Context,
        databaseName: String = DEFAULT_DATABASE_NAME,
    ): RoomGamePersistenceStore =
        RoomGamePersistenceStore(build(context, databaseName).gameDao())

    fun createRepertoireStore(
        context: Context,
        databaseName: String = DEFAULT_DATABASE_NAME,
    ): RoomRepertoireStore =
        RoomRepertoireStore(build(context, databaseName).repertoireDao())
}
