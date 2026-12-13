package com.lokeachess.core.chess.game

import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract implemented by `:core:database` (Room).
 */
interface GamePersistenceStore {
    suspend fun createGame(snapshot: PersistedGameSnapshot)

    suspend fun recordMove(
        updatedGame: PersistedGameSnapshot,
        newMove: MoveRecord,
        truncateFromPly: Int,
    )

    suspend fun updateGameState(updatedGame: PersistedGameSnapshot)

    suspend fun getGame(gameId: String): PersistedGameSnapshot?

    suspend fun getLatestOngoingGame(): PersistedGameSnapshot?

    fun observeSavedGames(): Flow<List<GameSummary>>

    suspend fun deleteGame(gameId: String)

    suspend fun getSettings(): GameSettings

    suspend fun saveSettings(settings: GameSettings)
}
