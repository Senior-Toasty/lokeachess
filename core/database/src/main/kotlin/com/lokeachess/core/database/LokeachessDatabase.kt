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

@Database(
    entities = [
        GameEntity::class,
        MoveEntity::class,
        GameSettingsEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class LokeachessDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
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

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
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
}
