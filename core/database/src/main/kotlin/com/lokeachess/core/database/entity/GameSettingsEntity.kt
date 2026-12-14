package com.lokeachess.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "game_settings")
data class GameSettingsEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Int = 1,
    @ColumnInfo(name = "default_base_time_ms")
    val defaultBaseTimeMs: Long,
    @ColumnInfo(name = "default_increment_ms")
    val defaultIncrementMs: Long,
    @ColumnInfo(name = "default_white_player_name")
    val defaultWhitePlayerName: String,
    @ColumnInfo(name = "default_black_player_name")
    val defaultBlackPlayerName: String,
    @ColumnInfo(name = "confirm_before_abandon")
    val confirmBeforeAbandon: Boolean,
    @ColumnInfo(name = "auto_promote_to_queen")
    val autoPromoteToQueen: Boolean,
    @ColumnInfo(name = "default_variant", defaultValue = "STANDARD")
    val defaultVariant: String = "STANDARD",
    @ColumnInfo(name = "default_difficulty_level", defaultValue = "4")
    val defaultDifficultyLevel: Int = 4,
    @ColumnInfo(name = "board_orientation_mode", defaultValue = "AUTO_TURN")
    val boardOrientationMode: String = "AUTO_TURN",
    @ColumnInfo(name = "manual_board_orientation", defaultValue = "WHITE")
    val manualBoardOrientation: String = "WHITE",
    @ColumnInfo(name = "symmetric_piece_orientation", defaultValue = "0")
    val symmetricPieceOrientation: Boolean = false,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
)
