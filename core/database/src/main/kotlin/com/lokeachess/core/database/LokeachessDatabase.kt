package com.lokeachess.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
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
    version = 1,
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
    val ALL: Array<Migration> = emptyArray()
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
