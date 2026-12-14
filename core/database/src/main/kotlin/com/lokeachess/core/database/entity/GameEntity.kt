package com.lokeachess.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "games")
data class GameEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "white_player_name")
    val whitePlayerName: String,
    @ColumnInfo(name = "black_player_name")
    val blackPlayerName: String,
    @ColumnInfo(name = "initial_fen")
    val initialFen: String,
    @ColumnInfo(name = "current_fen")
    val currentFen: String,
    @ColumnInfo(name = "current_ply")
    val currentPly: Int,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "winner_side")
    val winnerSide: String?,
    @ColumnInfo(name = "draw_reason")
    val drawReason: String?,
    @ColumnInfo(name = "variant", defaultValue = "STANDARD")
    val variant: String = "STANDARD",
    @ColumnInfo(name = "difficulty_level", defaultValue = "4")
    val difficultyLevel: Int = 4,
    @ColumnInfo(name = "draw_offer_by")
    val drawOfferBy: String? = null,
    @ColumnInfo(name = "time_control_base_ms")
    val timeControlBaseMs: Long,
    @ColumnInfo(name = "time_control_increment_ms")
    val timeControlIncrementMs: Long,
    @ColumnInfo(name = "white_remaining_ms")
    val whiteRemainingMs: Long,
    @ColumnInfo(name = "black_remaining_ms")
    val blackRemainingMs: Long,
    @ColumnInfo(name = "active_clock_side")
    val activeClockSide: String?,
    @ColumnInfo(name = "is_clock_running")
    val isClockRunning: Boolean,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
)
