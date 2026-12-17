package com.lokeachess.core.database

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.game.GamePersistenceStore
import com.lokeachess.core.chess.game.BoardOrientationMode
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
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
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
        try {
            gameDao.getGameWithMoves(gameId)?.toDomainOrNull()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }

    override suspend fun getLatestOngoingGame(): PersistedGameSnapshot? =
        try {
            gameDao.getOngoingGamesWithMoves().firstNotNullOfOrNull { it.toDomainOrNull() }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }

    override fun observeSavedGames(): Flow<List<GameSummary>> =
        gameDao.observeAllGames()
            .map { entities -> entities.mapNotNull { it.toSummaryOrNull() } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }

    override suspend fun deleteGame(gameId: String) {
        gameDao.deleteGameById(gameId)
    }

    override suspend fun getSettings(): GameSettings {
        val entity = try {
            gameDao.getSettings()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } ?: return GameSettings()

        val defaults = GameSettings()
        val clockConfig = toClockConfigOrNull(
            baseTimeMs = entity.defaultBaseTimeMs,
            incrementMs = entity.defaultIncrementMs,
        ) ?: defaults.defaultClockConfig
        return GameSettings(
            defaultClockConfig = clockConfig,
            defaultWhitePlayerName = entity.defaultWhitePlayerName.ifBlank { defaults.defaultWhitePlayerName },
            defaultBlackPlayerName = entity.defaultBlackPlayerName.ifBlank { defaults.defaultBlackPlayerName },
            confirmBeforeAbandon = entity.confirmBeforeAbandon,
            autoPromoteToQueen = entity.autoPromoteToQueen,
            defaultVariant = parseEnumOrNull<ChessVariant>(entity.defaultVariant)
                ?: defaults.defaultVariant,
            defaultDifficulty = DifficultyLevel.fromLevel(entity.defaultDifficultyLevel),
            boardOrientationMode = parseEnumOrNull<BoardOrientationMode>(entity.boardOrientationMode)
                ?: defaults.boardOrientationMode,
            manualBoardOrientation = parseEnumOrNull<ChessSide>(entity.manualBoardOrientation)
                ?: defaults.manualBoardOrientation,
            symmetricPieceOrientation = entity.symmetricPieceOrientation,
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
                defaultVariant = settings.defaultVariant.name,
                defaultDifficultyLevel = settings.defaultDifficulty.level,
                boardOrientationMode = settings.boardOrientationMode.name,
                manualBoardOrientation = settings.manualBoardOrientation.name,
                symmetricPieceOrientation = settings.symmetricPieceOrientation,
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
    variant = variant.name,
    difficultyLevel = difficulty.level,
    drawOfferBy = drawOfferBy?.name,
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
    isDrop = isDrop,
    whiteRemainingMsBefore = whiteRemainingMsBefore,
    blackRemainingMsBefore = blackRemainingMsBefore,
    whiteRemainingMsAfter = whiteRemainingMsAfter,
    blackRemainingMsAfter = blackRemainingMsAfter,
)

private inline fun <reified T : Enum<T>> parseEnumOrNull(raw: String): T? =
    enumValues<T>().firstOrNull { it.name == raw }

private fun toClockConfigOrNull(baseTimeMs: Long, incrementMs: Long): ChessClockConfig? =
    if (baseTimeMs < 0L || incrementMs < 0L) {
        null
    } else {
        ChessClockConfig(baseTimeMs = baseTimeMs, incrementMs = incrementMs)
    }

/**
 * Variant names whose rules were removed. Their rows are kept in the database but must
 * not be restored: the stored moves were generated under rules the app no longer has.
 */
private val RETIRED_VARIANT_NAMES = setOf("FOG_OF_WAR", "FOGOFWAR", "FOG_OF_WAR_RETIRED")

internal fun isRetiredVariant(storedName: String): Boolean =
    RETIRED_VARIANT_NAMES.contains(storedName.trim().uppercase())

private fun GameWithMoves.toDomainOrNull(): PersistedGameSnapshot? {
    if (game.id.isBlank() || game.initialFen.isBlank() || game.currentFen.isBlank()) return null
    if (isRetiredVariant(game.variant)) return null
    val status = parseEnumOrNull<GameStatus>(game.status) ?: return null
    val winner = game.winnerSide?.let { parseEnumOrNull<ChessSide>(it) ?: return null }
    val drawReason = game.drawReason?.let { parseEnumOrNull<ChessDrawReason>(it) ?: return null }
    val activeClockSide = game.activeClockSide?.let { parseEnumOrNull<ChessSide>(it) ?: return null }
    val variant = parseEnumOrNull<ChessVariant>(game.variant) ?: ChessVariant.STANDARD
    val difficulty = DifficultyLevel.fromLevel(game.difficultyLevel)
    val drawOfferBy = game.drawOfferBy?.let { parseEnumOrNull<ChessSide>(it) ?: return null }
    val clockConfig = toClockConfigOrNull(
        baseTimeMs = game.timeControlBaseMs,
        incrementMs = game.timeControlIncrementMs,
    ) ?: return null
    if (game.whiteRemainingMs < 0L || game.blackRemainingMs < 0L) return null

    val domainMoves = ArrayList<MoveRecord>(moves.size)
    for (entity in moves.sortedBy { it.plyIndex }) {
        val domainMove = entity.toDomainOrNull() ?: return null
        domainMoves += domainMove
    }
    domainMoves.forEachIndexed { index, move ->
        if (move.plyIndex != index + 1) return null
    }
    if (game.currentPly < 0 || game.currentPly > domainMoves.size) return null

    return PersistedGameSnapshot(
        gameId = game.id,
        whitePlayerName = game.whitePlayerName.ifBlank { "White" },
        blackPlayerName = game.blackPlayerName.ifBlank { "Black" },
        initialFen = game.initialFen,
        currentFen = game.currentFen,
        currentPly = game.currentPly,
        status = status,
        winner = winner,
        drawReason = drawReason,
        variant = variant,
        difficulty = difficulty,
        drawOfferBy = drawOfferBy,
        clockConfig = clockConfig,
        whiteRemainingMs = game.whiteRemainingMs,
        blackRemainingMs = game.blackRemainingMs,
        activeClockSide = activeClockSide,
        isClockRunning = game.isClockRunning,
        createdAtEpochMs = game.createdAtEpochMs,
        updatedAtEpochMs = game.updatedAtEpochMs,
        moves = domainMoves,
    )
}

private fun MoveEntity.toDomainOrNull(): MoveRecord? {
    if (plyIndex < 1 || uci.isBlank() || san.isBlank() || fenBefore.isBlank() || fenAfter.isBlank()) {
        return null
    }
    val side = parseEnumOrNull<ChessSide>(movedSide) ?: return null
    val captured = when {
        capturedSide == null && capturedRole == null -> null
        capturedSide != null && capturedRole != null -> ChessPieceModel(
            side = parseEnumOrNull<ChessSide>(capturedSide) ?: return null,
            role = parseEnumOrNull<ChessPieceRole>(capturedRole) ?: return null,
        )
        else -> return null
    }
    val promotion = promotionRole?.let { parseEnumOrNull<ChessPieceRole>(it) ?: return null }
    if (whiteRemainingMsBefore < 0L ||
        blackRemainingMsBefore < 0L ||
        whiteRemainingMsAfter < 0L ||
        blackRemainingMsAfter < 0L
    ) {
        return null
    }

    return MoveRecord(
        plyIndex = plyIndex,
        uci = uci,
        san = san,
        fenBefore = fenBefore,
        fenAfter = fenAfter,
        movedSide = side,
        capturedPiece = captured,
        promotion = promotion,
        isCheck = isCheck,
        isCheckmate = isCheckmate,
        isCastling = isCastling,
        isEnPassant = isEnPassant,
        isDrop = isDrop,
        whiteRemainingMsBefore = whiteRemainingMsBefore,
        blackRemainingMsBefore = blackRemainingMsBefore,
        whiteRemainingMsAfter = whiteRemainingMsAfter,
        blackRemainingMsAfter = blackRemainingMsAfter,
    )
}

private fun GameEntity.toSummaryOrNull(): GameSummary? {
    if (id.isBlank() || currentFen.isBlank() || currentPly < 0) return null
    if (isRetiredVariant(variant)) return null
    val parsedStatus = parseEnumOrNull<GameStatus>(status) ?: return null
    val parsedWinner = winnerSide?.let { parseEnumOrNull<ChessSide>(it) ?: return null }
    val parsedDrawReason = drawReason?.let { parseEnumOrNull<ChessDrawReason>(it) ?: return null }
    val parsedVariant = parseEnumOrNull<ChessVariant>(variant) ?: ChessVariant.STANDARD
    val parsedDifficulty = DifficultyLevel.fromLevel(difficultyLevel)
    val clockConfig = toClockConfigOrNull(
        baseTimeMs = timeControlBaseMs,
        incrementMs = timeControlIncrementMs,
    ) ?: return null
    if (whiteRemainingMs < 0L || blackRemainingMs < 0L) return null

    return GameSummary(
        gameId = id,
        whitePlayerName = whitePlayerName.ifBlank { "White" },
        blackPlayerName = blackPlayerName.ifBlank { "Black" },
        currentFen = currentFen,
        currentPly = currentPly,
        status = parsedStatus,
        winner = parsedWinner,
        drawReason = parsedDrawReason,
        variant = parsedVariant,
        difficulty = parsedDifficulty,
        clockConfig = clockConfig,
        whiteRemainingMs = whiteRemainingMs,
        blackRemainingMs = blackRemainingMs,
        updatedAtEpochMs = updatedAtEpochMs,
    )
}
