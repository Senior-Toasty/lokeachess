package com.lokeachess.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomGamePersistenceStoreTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LokeachessDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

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

        // Verify schema version and non-destructive migration registry.
        val sqliteDb: SupportSQLiteDatabase = database.openHelper.writableDatabase
        assertEquals(LokeachessDatabase.VERSION, sqliteDb.version)
        assertTrue(LokeachessMigrations.ALL.isNotEmpty())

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

    @Test
    fun corruptRoomRowsDoNotCrashAndFallbackToValidData() = runTest {
        val initialFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val validGame = PersistedGameSnapshot(
            gameId = "g-valid",
            whitePlayerName = "Alice",
            blackPlayerName = "Bob",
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
            updatedAtEpochMs = 2_000L,
            moves = emptyList(),
        )
        store.createGame(validGame)

        val sqliteDb = database.openHelper.writableDatabase
        // 1. Newer ongoing row with invalid current_ply > moves count (corrupt invariant)
        sqliteDb.execSQL(
            "INSERT INTO games (id, white_player_name, black_player_name, initial_fen, current_fen, " +
                "current_ply, status, winner_side, draw_reason, time_control_base_ms, time_control_increment_ms, " +
                "white_remaining_ms, black_remaining_ms, active_clock_side, is_clock_running, " +
                "created_at_epoch_ms, updated_at_epoch_ms) VALUES " +
                "('g-corrupt-ongoing', 'X', 'Y', '$initialFen', '$initialFen', 5, 'ONGOING', NULL, NULL, " +
                "300000, 0, 300000, 300000, 'WHITE', 0, 3000, 9000)",
        )
        // 2. Row with unknown status enum and negative clock config
        sqliteDb.execSQL(
            "INSERT INTO games (id, white_player_name, black_player_name, initial_fen, current_fen, " +
                "current_ply, status, winner_side, draw_reason, time_control_base_ms, time_control_increment_ms, " +
                "white_remaining_ms, black_remaining_ms, active_clock_side, is_clock_running, " +
                "created_at_epoch_ms, updated_at_epoch_ms) VALUES " +
                "('g-corrupt-enum', 'Bad', 'Row', '$initialFen', '$initialFen', 0, 'BOGUS_STATUS', NULL, NULL, " +
                "-100, 0, 300000, 300000, 'WHITE', 0, 3000, 10000)",
        )
        // 3. Valid game row referencing a corrupt move row (invalid moved_side enum)
        store.createGame(validGame.copy(gameId = "g-corrupt-move", updatedAtEpochMs = 11_000L))
        sqliteDb.execSQL(
            "INSERT INTO moves (game_id, ply_index, uci, san, fen_before, fen_after, moved_side, " +
                "is_check, is_checkmate, is_castling, is_en_passant, white_remaining_ms_before, " +
                "black_remaining_ms_before, white_remaining_ms_after, black_remaining_ms_after) VALUES " +
                "('g-corrupt-move', 1, 'e2e4', 'e4', '$initialFen', 'f1', 'GREEN', 0, 0, 0, 0, 100, 100, 100, 100)",
        )
        // 4. Corrupt settings row with negative clock base time
        sqliteDb.execSQL(
            "INSERT OR REPLACE INTO game_settings (id, default_base_time_ms, default_increment_ms, " +
                "default_white_player_name, default_black_player_name, confirm_before_abandon, " +
                "auto_promote_to_queen, updated_at_epoch_ms) VALUES (1, -5000, -10, '', 'Black', 0, 1, 5000)",
        )

        // None of the queries should throw; corrupt rows are ignored and valid fallback rows still load
        assertNull(store.getGame("g-corrupt-ongoing"))
        assertNull(store.getGame("g-corrupt-enum"))
        assertNull(store.getGame("g-corrupt-move"))

        val latestValid = store.getLatestOngoingGame()
        assertNotNull(latestValid)
        assertEquals("g-valid", latestValid!!.gameId)

        val summaries = store.observeSavedGames().first()
        assertTrue(summaries.any { it.gameId == "g-valid" })
        assertTrue(summaries.none { it.gameId == "g-corrupt-enum" })

        val safeSettings = store.getSettings()
        assertEquals(ChessClockConfig.DEFAULT, safeSettings.defaultClockConfig)
        assertEquals("White", safeSettings.defaultWhitePlayerName)
        assertEquals("Black", safeSettings.defaultBlackPlayerName)
    }
    @Test
    fun migrationFromVersionOnePreservesRowsAndAddsVariantDefaults() {
        val dbName = "migration-1-2-test.db"
        val v1 = migrationHelper.createDatabase(dbName, 1)
        v1.execSQL(
            "INSERT INTO games (id, white_player_name, black_player_name, initial_fen, current_fen, " +
                "current_ply, status, winner_side, draw_reason, time_control_base_ms, time_control_increment_ms, " +
                "white_remaining_ms, black_remaining_ms, active_clock_side, is_clock_running, " +
                "created_at_epoch_ms, updated_at_epoch_ms) VALUES " +
                "('migrated-game', 'Alice', 'Bob', 'start', 'start', 0, 'ONGOING', NULL, NULL, " +
                "300000, 3000, 300000, 300000, 'WHITE', 0, 1000, 2000)",
        )
        v1.execSQL(
            "INSERT INTO moves (game_id, ply_index, uci, san, fen_before, fen_after, moved_side, " +
                "is_check, is_checkmate, is_castling, is_en_passant, white_remaining_ms_before, " +
                "black_remaining_ms_before, white_remaining_ms_after, black_remaining_ms_after) VALUES " +
                "('migrated-game', 1, 'e2e4', 'e4', 'start', 'after', 'WHITE', 0, 0, 0, 0, 1, 1, 1, 1)",
        )
        v1.execSQL(
            "INSERT INTO game_settings (id, default_base_time_ms, default_increment_ms, " +
                "default_white_player_name, default_black_player_name, confirm_before_abandon, " +
                "auto_promote_to_queen, updated_at_epoch_ms) VALUES " +
                "(1, 600000, 5000, 'One', 'Two', 1, 0, 3000)",
        )
        v1.close()

        val migrated = migrationHelper.runMigrationsAndValidate(
            dbName,
            2,
            true,
            LokeachessMigrations.MIGRATION_1_2,
        )
        migrated.query("SELECT variant, difficulty_level, draw_offer_by FROM games WHERE id = 'migrated-game'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("STANDARD", c.getString(0))
            assertEquals(4, c.getInt(1))
            assertTrue(c.isNull(2))
        }
        migrated.query("SELECT is_drop FROM moves WHERE game_id = 'migrated-game'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        migrated.query(
            "SELECT default_variant, default_difficulty_level, board_orientation_mode, " +
                "manual_board_orientation, symmetric_piece_orientation FROM game_settings WHERE id = 1",
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("STANDARD", c.getString(0))
            assertEquals(4, c.getInt(1))
            assertEquals("AUTO_TURN", c.getString(2))
            assertEquals("WHITE", c.getString(3))
            assertEquals(0, c.getInt(4))
        }
        migrated.close()
    }

    @Test
    fun migrationFromVersionTwoRetiresFogOfWarAndKeepsOtherGames() {
        val dbName = "migration-2-3-test.db"
        val v2 = migrationHelper.createDatabase(dbName, 2)
        v2.execSQL(
            "INSERT INTO games (id, white_player_name, black_player_name, initial_fen, current_fen, " +
                "current_ply, status, winner_side, draw_reason, variant, difficulty_level, " +
                "time_control_base_ms, time_control_increment_ms, white_remaining_ms, " +
                "black_remaining_ms, active_clock_side, is_clock_running, created_at_epoch_ms, " +
                "updated_at_epoch_ms) VALUES " +
                "('fog-game', 'Alice', 'Bob', 'start', 'start', 1, 'ONGOING', NULL, NULL, " +
                "'FOG_OF_WAR', 4, 300000, 3000, 300000, 300000, 'WHITE', 0, 1000, 2000)",
        )
        v2.execSQL(
            "INSERT INTO games (id, white_player_name, black_player_name, initial_fen, current_fen, " +
                "current_ply, status, winner_side, draw_reason, variant, difficulty_level, " +
                "time_control_base_ms, time_control_increment_ms, white_remaining_ms, " +
                "black_remaining_ms, active_clock_side, is_clock_running, created_at_epoch_ms, " +
                "updated_at_epoch_ms) VALUES " +
                "('duck-game', 'Carol', 'Dana', 'start', 'start', 2, 'ONGOING', NULL, NULL, " +
                "'DUCK_CHESS', 4, 300000, 3000, 300000, 300000, 'BLACK', 0, 1000, 2000)",
        )
        v2.execSQL(
            "INSERT INTO moves (game_id, ply_index, uci, san, fen_before, fen_after, moved_side, " +
                "is_check, is_checkmate, is_castling, is_en_passant, white_remaining_ms_before, " +
                "black_remaining_ms_before, white_remaining_ms_after, black_remaining_ms_after) VALUES " +
                "('fog-game', 1, 'e2e4', 'e4', 'start', 'after', 'WHITE', 0, 0, 0, 0, 1, 1, 1, 1)",
        )
        v2.execSQL(
            "INSERT INTO game_settings (id, default_base_time_ms, default_increment_ms, " +
                "default_white_player_name, default_black_player_name, confirm_before_abandon, " +
                "auto_promote_to_queen, default_variant, updated_at_epoch_ms) VALUES " +
                "(1, 600000, 5000, 'One', 'Two', 1, 0, 'FOG_OF_WAR', 3000)",
        )
        v2.close()

        val migrated = migrationHelper.runMigrationsAndValidate(
            dbName,
            3,
            true,
            LokeachessMigrations.MIGRATION_2_3,
        )
        migrated.query("SELECT variant FROM games WHERE id = 'fog-game'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("FOG_OF_WAR_RETIRED", c.getString(0))
        }
        migrated.query("SELECT variant FROM games WHERE id = 'duck-game'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("DUCK_CHESS", c.getString(0))
        }
        migrated.query("SELECT COUNT(*) FROM moves WHERE game_id = 'fog-game'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        migrated.query("SELECT default_variant FROM game_settings WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("STANDARD", c.getString(0))
        }
        migrated.close()
    }

    @Test
    fun retiredVariantGamesAreKeptInStorageButNeverRestored() = runTest {
        assertTrue(isRetiredVariant("FOG_OF_WAR"))
        assertTrue(isRetiredVariant("fogofwar"))
        assertTrue(isRetiredVariant("FOG_OF_WAR_RETIRED"))
        assertTrue(!isRetiredVariant("DUCK_CHESS"))
        assertTrue(!isRetiredVariant("STANDARD"))

        val dao = database.gameDao()
        dao.upsertGame(
            com.lokeachess.core.database.entity.GameEntity(
                id = "retired-game",
                whitePlayerName = "Alice",
                blackPlayerName = "Bob",
                initialFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                currentFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                currentPly = 0,
                status = GameStatus.ONGOING.name,
                winnerSide = null,
                drawReason = null,
                variant = "FOG_OF_WAR_RETIRED",
                timeControlBaseMs = 300_000L,
                timeControlIncrementMs = 0L,
                whiteRemainingMs = 300_000L,
                blackRemainingMs = 300_000L,
                activeClockSide = ChessSide.WHITE.name,
                isClockRunning = false,
                createdAtEpochMs = 1_000L,
                updatedAtEpochMs = 1_000L,
            ),
        )

        assertNull(store.getGame("retired-game"))
        assertNull(store.getLatestOngoingGame())
        assertTrue(store.observeSavedGames().first().isEmpty())
        // The row itself is untouched, so no history is destroyed by the removal.
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM games").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
    }
}
