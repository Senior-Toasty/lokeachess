package com.lokeachess.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.lokeachess.core.database.entity.GameEntity
import com.lokeachess.core.database.entity.GameSettingsEntity
import com.lokeachess.core.database.entity.GameWithMoves
import com.lokeachess.core.database.entity.MoveEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Upsert
    suspend fun upsertGame(game: GameEntity)

    @Update
    suspend fun updateGame(game: GameEntity)

    @Upsert
    suspend fun upsertMove(move: MoveEntity)

    @Upsert
    suspend fun upsertMoves(moves: List<MoveEntity>)

    @Query("DELETE FROM moves WHERE game_id = :gameId AND ply_index > :plyIndex")
    suspend fun deleteMovesAfterPly(gameId: String, plyIndex: Int)

    @Transaction
    suspend fun createGameWithMoves(game: GameEntity, moves: List<MoveEntity>) {
        upsertGame(game)
        if (moves.isNotEmpty()) {
            upsertMoves(moves)
        }
    }

    @Transaction
    suspend fun recordMoveTransaction(
        updatedGame: GameEntity,
        move: MoveEntity,
        truncateFromPly: Int,
    ) {
        upsertGame(updatedGame)
        deleteMovesAfterPly(updatedGame.id, truncateFromPly)
        upsertMove(move)
    }

    @Transaction
    @Query("SELECT * FROM games WHERE id = :gameId")
    suspend fun getGameWithMoves(gameId: String): GameWithMoves?

    @Transaction
    @Query("SELECT * FROM games WHERE status = 'ONGOING' ORDER BY updated_at_epoch_ms DESC LIMIT 1")
    suspend fun getLatestOngoingGameWithMoves(): GameWithMoves?

    @Transaction
    @Query("SELECT * FROM games WHERE status = 'ONGOING' ORDER BY updated_at_epoch_ms DESC")
    suspend fun getOngoingGamesWithMoves(): List<GameWithMoves>

    @Query("SELECT * FROM games ORDER BY updated_at_epoch_ms DESC")
    fun observeAllGames(): Flow<List<GameEntity>>

    @Query("DELETE FROM games WHERE id = :gameId")
    suspend fun deleteGameById(gameId: String)

    @Query("SELECT * FROM game_settings WHERE id = 1")
    suspend fun getSettings(): GameSettingsEntity?

    @Upsert
    suspend fun upsertSettings(settings: GameSettingsEntity)
}
