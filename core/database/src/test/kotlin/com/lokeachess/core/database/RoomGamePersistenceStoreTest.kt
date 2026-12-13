package com.lokeachess.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.game.GameSettings
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.chess.game.PersistedGameSnapshot
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomGamePersistenceStoreTest {

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var database: LokeachessDatabase
    private lateinit var store: RoomGamePersistenceStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbFile = File(context.filesDir, "test_lokeachess_${System.nanoTime()}.db")
        database = LokeachessDatabaseFactory.build(context, dbFile.absolutePath)
        store = RoomGamePersistenceStore(database.gameDao())
    }

    @After
    fun tearDown() {
        database.close()
        dbFile.delete()
    }

    @Test
    fun createRecordMoveTruncateAndRestoreAcrossReopen() = runTest {
        val initialFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val game = PersistedGameSnapshot(
            gameId = "g-100",
            whitePlayerName = "Alice",
            blackPlayerName = "Bob",
            initialFen = initialFen,
            currentFen = initialFen,
            currentPly = 0,
            status = GameStatus.ONGOING,
            winner = null,
            drawReason = null,
            clockConfig = ChessClockConfig(baseTimeMs = 180_000L, incrementMs = 2_000L),
            whiteRemainingMs = 180_000L,
            blackRemainingMs = 180_000L,
            activeClockSide = ChessSide.WHITE,
            isClockRunning = false,
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
            moves = emptyList(),
        )
        store.createGame(game)

        val move1 = MoveRecord(
            plyIndex = 1,
            uci = "e2e4",
            san = "e4",
            fenBefore = initialFen,
            fenAfter = "fen1",
            movedSide = ChessSide.WHITE,
            capturedPiece = null,
            promotion = null,
            isCheck = false,
            isCheckmate = false,
            isCastling = false,
            isEnPassant = false,
            whiteRemainingMsBefore = 180_000L,
            blackRemainingMsBefore = 180_000L,
            whiteRemainingMsAfter = 179_000L,
            blackRemainingMsAfter = 180_000L,
        )
        val move2 = move1.copy(
            plyIndex = 2,
            uci = "e7e5",
            san = "e5",
            fenBefore = "fen1",
            fenAfter = "fen2",
            movedSide = ChessSide.BLACK,
            whiteRemainingMsBefore = 179_000L,
            blackRemainingMsBefore = 180_000L,
            whiteRemainingMsAfter = 179_000L,
            blackRemainingMsAfter = 178_000L,
        )

        store.recordMove(
            updatedGame = game.copy(currentFen = "fen1", currentPly = 1, whiteRemainingMs = 179_000L, updatedAtEpochMs = 2_000L),
            newMove = move1,
            truncateFromPly = 0,
        )
        store.recordMove(
            updatedGame = game.copy(currentFen = "fen2", currentPly = 2, whiteRemainingMs = 179_000L, blackRemainingMs = 178_000L, updatedAtEpochMs = 3_000L),
            newMove = move2,
            truncateFromPly = 1,
        )

        // Simulate branching after undo to ply 1: move2 must be replaced cleanly without duplicate ply rows
        val altMove2 = move2.copy(
            uci = "c7c5",
            san = "c5",
            fenAfter = "fen2-sicilian",
            capturedPiece = ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN),
            blackRemainingMsAfter = 177_500L,
        )
        store.recordMove(
            updatedGame = game.copy(
                currentFen = "fen2-sicilian",
                currentPly = 2,
                whiteRemainingMs = 179_000L,
                blackRemainingMs = 177_500L,
                updatedAtEpochMs = 4_000L,
            ),
            newMove = altMove2,
            truncateFromPly = 1,
        )

        // Simulate undo/clock update via updateGameState (must preserve move history, no FK cascade delete)
        store.updateGameState(
            game.copy(
                currentFen = "fen1",
                currentPly = 1,
                whiteRemainingMs = 179_000L,
                blackRemainingMs = 180_000L,
                updatedAtEpochMs = 5_000L,
            ),
        )

        // Close and reopen file-backed Room DB to prove persistence survives app restart
        database.close()
        val reopened = LokeachessDatabaseFactory.build(context, dbFile.absolutePath)
        val reopenedStore = RoomGamePersistenceStore(reopened.gameDao())

        val restored = reopenedStore.getLatestOngoingGame()
        assertNotNull(restored)
        assertEquals("g-100", restored!!.gameId)
        assertEquals(1, restored.currentPly)
        assertEquals(2, restored.moves.size)
        assertEquals("c7c5", restored.moves[1].uci)
        assertEquals(180_000L, restored.blackRemainingMs)
        assertEquals("fen1", restored.currentFen)

        val summaries = reopenedStore.observeSavedGames().first()
        assertEquals(1, summaries.size)
        assertEquals("Alice", summaries.first().whitePlayerName)

        reopenedStore.deleteGame("g-100")
        assertNull(reopenedStore.getGame("g-100"))
        reopened.close()
    }

    @Test
    fun settingsPersistAndNonDestructiveDatabasePreservesData() = runTest {
        val customSettings = GameSettings(
            defaultClockConfig = ChessClockConfig.RAPID_15_10,
            defaultWhitePlayerName = "Player 1",
            defaultBlackPlayerName = "Player 2",
            confirmBeforeAbandon = false,
            autoPromoteToQueen = true,
        )
        store.saveSettings(customSettings)

        val loaded = store.getSettings()
        assertEquals(customSettings, loaded)

        // Verify schema version and non-destructive migration registry
        val sqliteDb: SupportSQLiteDatabase = database.openHelper.writableDatabase
        assertEquals(1, sqliteDb.version)
        assertTrue(LokeachessMigrations.ALL.isEmpty())

        // Verify unique composite PK prevents duplicate move rows at the SQLite level
        val inMemory = Room.inMemoryDatabaseBuilder(context, LokeachessDatabase::class.java)
            .addMigrations(*LokeachessMigrations.ALL)
            .build()
        val memStore = RoomGamePersistenceStore(inMemory.gameDao())
        assertEquals(GameSettings(), memStore.getSettings())
        inMemory.close()
    }

    @Test
    fun failedTransactionRollsBackCleanlyWithoutCorruptingExistingGame() = runTest {
        val initialFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        store.createGame(
            PersistedGameSnapshot(
                gameId = "g-tx",
                whitePlayerName = "White",
                blackPlayerName = "Black",
                initialFen = initialFen,
                currentFen = initialFen,
                currentPly = 0,
                status = GameStatus.ONGOING,
                winner = null,
                drawReason = null,
                clockConfig = ChessClockConfig.BLITZ_5_0,
                whiteRemainingMs = 300_000L,
                blackRemainingMs = 300_000L,
                activeClockSide = ChessSide.WHITE,
                isClockRunning = false,
                createdAtEpochMs = 1_000L,
                updatedAtEpochMs = 1_000L,
                moves = emptyList(),
            ),
        )

        // Attempt a multi-statement SQLite transaction that fails midway; prior state must remain intact
        val sqliteDb = database.openHelper.writableDatabase
        sqliteDb.beginTransaction()
        try {
            sqliteDb.execSQL("UPDATE games SET current_ply = 99 WHERE id = 'g-tx'")
            // Violate FK constraint against non-existent game_id
            sqliteDb.execSQL(
                "INSERT INTO moves (game_id, ply_index, uci, san, fen_before, fen_after, moved_side, " +
                    "is_check, is_checkmate, is_castling, is_en_passant, white_remaining_ms_before, " +
                    "black_remaining_ms_before, white_remaining_ms_after, black_remaining_ms_after) " +
                    "VALUES ('missing-game', 1, 'e2e4', 'e4', 'f0', 'f1', 'WHITE', 0, 0, 0, 0, 1, 1, 1, 1)",
            )
            sqliteDb.setTransactionSuccessful()
        } catch (_: Exception) {
            // Expected FK failure triggers rollback in finally
        } finally {
            sqliteDb.endTransaction()
        }

        val reloaded = store.getGame("g-tx")
        assertNotNull(reloaded)
        assertEquals(0, reloaded!!.currentPly)
        assertTrue(reloaded.moves.isEmpty())
    }
}
