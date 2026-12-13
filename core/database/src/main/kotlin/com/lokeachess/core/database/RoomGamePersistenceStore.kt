package com.lokeachess.core.database

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.game.GamePersistenceStore
import com.lokeachess.core.chess.game.GameSettings
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.GameSummary
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.chess.game.PersistedGameSnapshot
import com.lokeachess.core.database.dao.GameDao
import com.lokeachess.core.database.entity.GameEntity
import com.lokeachess.core.database.entity.GameSettingsEntity
import com.lokeachess.core.database.entity.GameWithMoves
import com.lokeachess.core.database.entity.MoveEntity
import com.lokeachess.core.rust.ChessDrawReason
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomGamePersistenceStore(
    private val gameDao: GameDao,
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
) : GamePersistenceStore {

    override suspend fun createGame(snapshot: PersistedGameSnapshot) {
        gameDao.createGameWithMoves(
            game = snapshot.toEntity(),
            moves = snapshot.moves.map { it.toEntity(snapshot.gameId) },
        )
    }

    override suspend fun recordMove(
        updatedGame: PersistedGameSnapshot,
        newMove: MoveRecord,
        truncateFromPly: Int,
    ) {
        gameDao.recordMoveTransaction(
            updatedGame = updatedGame.toEntity(),
            move = newMove.toEntity(updatedGame.gameId),
            truncateFromPly = truncateFromPly,
        )
    }

    override suspend fun updateGameState(updatedGame: PersistedGameSnapshot) {
        gameDao.upsertGame(updatedGame.toEntity())
    }

    override suspend fun getGame(gameId: String): PersistedGameSnapshot? =
        gameDao.getGameWithMoves(gameId)?.toDomain()

    override suspend fun getLatestOngoingGame(): PersistedGameSnapshot? =
        gameDao.getLatestOngoingGameWithMoves()?.toDomain()

    override fun observeSavedGames(): Flow<List<GameSummary>> =
        gameDao.observeAllGames().map { entities ->
            entities.map { it.toSummary() }
        }

    override suspend fun deleteGame(gameId: String) {
        gameDao.deleteGameById(gameId)
    }

    override suspend fun getSettings(): GameSettings {
        val entity = gameDao.getSettings() ?: return GameSettings()
        return GameSettings(
            defaultClockConfig = ChessClockConfig(
                baseTimeMs = entity.defaultBaseTimeMs,
                incrementMs = entity.defaultIncrementMs,
            ),
            defaultWhitePlayerName = entity.defaultWhitePlayerName,
            defaultBlackPlayerName = entity.defaultBlackPlayerName,
            confirmBeforeAbandon = entity.confirmBeforeAbandon,
            autoPromoteToQueen = entity.autoPromoteToQueen,
        )
    }

    override suspend fun saveSettings(settings: GameSettings) {
        gameDao.upsertSettings(
            GameSettingsEntity(
                id = 1,
                defaultBaseTimeMs = settings.defaultClockConfig.baseTimeMs,
                defaultIncrementMs = settings.defaultClockConfig.incrementMs,
                defaultWhitePlayerName = settings.defaultWhitePlayerName,
                defaultBlackPlayerName = settings.defaultBlackPlayerName,
                confirmBeforeAbandon = settings.confirmBeforeAbandon,
                autoPromoteToQueen = settings.autoPromoteToQueen,
                updatedAtEpochMs = wallClockMs(),
            ),
        )
    }
}

private fun PersistedGameSnapshot.toEntity(): GameEntity = GameEntity(
    id = gameId,
    whitePlayerName = whitePlayerName,
    blackPlayerName = blackPlayerName,
    initialFen = initialFen,
    currentFen = currentFen,
    currentPly = currentPly,
    status = status.name,
    winnerSide = winner?.name,
    drawReason = drawReason?.name,
    timeControlBaseMs = clockConfig.baseTimeMs,
    timeControlIncrementMs = clockConfig.incrementMs,
    whiteRemainingMs = whiteRemainingMs,
    blackRemainingMs = blackRemainingMs,
    activeClockSide = activeClockSide?.name,
    isClockRunning = isClockRunning,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun MoveRecord.toEntity(gameId: String): MoveEntity = MoveEntity(
    gameId = gameId,
    plyIndex = plyIndex,
    uci = uci,
    san = san,
    fenBefore = fenBefore,
    fenAfter = fenAfter,
    movedSide = movedSide.name,
    capturedSide = capturedPiece?.side?.name,
    capturedRole = capturedPiece?.role?.name,
    promotionRole = promotion?.name,
    isCheck = isCheck,
    isCheckmate = isCheckmate,
    isCastling = isCastling,
    isEnPassant = isEnPassant,
    whiteRemainingMsBefore = whiteRemainingMsBefore,
    blackRemainingMsBefore = blackRemainingMsBefore,
    whiteRemainingMsAfter = whiteRemainingMsAfter,
    blackRemainingMsAfter = blackRemainingMsAfter,
)

private fun GameWithMoves.toDomain(): PersistedGameSnapshot = PersistedGameSnapshot(
    gameId = game.id,
    whitePlayerName = game.whitePlayerName,
    blackPlayerName = game.blackPlayerName,
    initialFen = game.initialFen,
    currentFen = game.currentFen,
    currentPly = game.currentPly,
    status = GameStatus.valueOf(game.status),
    winner = game.winnerSide?.let { ChessSide.valueOf(it) },
    drawReason = game.drawReason?.let { ChessDrawReason.valueOf(it) },
    clockConfig = ChessClockConfig(
        baseTimeMs = game.timeControlBaseMs,
        incrementMs = game.timeControlIncrementMs,
    ),
    whiteRemainingMs = game.whiteRemainingMs,
    blackRemainingMs = game.blackRemainingMs,
    activeClockSide = game.activeClockSide?.let { ChessSide.valueOf(it) },
    isClockRunning = game.isClockRunning,
    createdAtEpochMs = game.createdAtEpochMs,
    updatedAtEpochMs = game.updatedAtEpochMs,
    moves = moves.sortedBy { it.plyIndex }.map { it.toDomain() },
)

private fun MoveEntity.toDomain(): MoveRecord {
    val captured = if (capturedSide != null && capturedRole != null) {
        ChessPieceModel(
            side = ChessSide.valueOf(capturedSide),
            role = ChessPieceRole.valueOf(capturedRole),
        )
    } else {
        null
    }
    return MoveRecord(
        plyIndex = plyIndex,
        uci = uci,
        san = san,
        fenBefore = fenBefore,
        fenAfter = fenAfter,
        movedSide = ChessSide.valueOf(movedSide),
        capturedPiece = captured,
        promotion = promotionRole?.let { ChessPieceRole.valueOf(it) },
        isCheck = isCheck,
        isCheckmate = isCheckmate,
        isCastling = isCastling,
        isEnPassant = isEnPassant,
        whiteRemainingMsBefore = whiteRemainingMsBefore,
        blackRemainingMsBefore = blackRemainingMsBefore,
        whiteRemainingMsAfter = whiteRemainingMsAfter,
        blackRemainingMsAfter = blackRemainingMsAfter,
    )
}

private fun GameEntity.toSummary(): GameSummary = GameSummary(
    gameId = id,
    whitePlayerName = whitePlayerName,
    blackPlayerName = blackPlayerName,
    currentFen = currentFen,
    currentPly = currentPly,
    status = GameStatus.valueOf(status),
    winner = winnerSide?.let { ChessSide.valueOf(it) },
    drawReason = drawReason?.let { ChessDrawReason.valueOf(it) },
    clockConfig = ChessClockConfig(
        baseTimeMs = timeControlBaseMs,
        incrementMs = timeControlIncrementMs,
    ),
    whiteRemainingMs = whiteRemainingMs,
    blackRemainingMs = blackRemainingMs,
    updatedAtEpochMs = updatedAtEpochMs,
)
