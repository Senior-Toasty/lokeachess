package com.lokeachess.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "moves",
    primaryKeys = ["game_id", "ply_index"],
    foreignKeys = [
        ForeignKey(
            entity = GameEntity::class,
            parentColumns = ["id"],
            childColumns = ["game_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["game_id"])],
)
data class MoveEntity(
    @ColumnInfo(name = "game_id")
    val gameId: String,
    @ColumnInfo(name = "ply_index")
    val plyIndex: Int,
    @ColumnInfo(name = "uci")
    val uci: String,
    @ColumnInfo(name = "san")
    val san: String,
    @ColumnInfo(name = "fen_before")
    val fenBefore: String,
    @ColumnInfo(name = "fen_after")
    val fenAfter: String,
    @ColumnInfo(name = "moved_side")
    val movedSide: String,
    @ColumnInfo(name = "captured_side")
    val capturedSide: String?,
    @ColumnInfo(name = "captured_role")
    val capturedRole: String?,
    @ColumnInfo(name = "promotion_role")
    val promotionRole: String?,
    @ColumnInfo(name = "is_check")
    val isCheck: Boolean,
    @ColumnInfo(name = "is_checkmate")
    val isCheckmate: Boolean,
    @ColumnInfo(name = "is_castling")
    val isCastling: Boolean,
    @ColumnInfo(name = "is_en_passant")
    val isEnPassant: Boolean,
    @ColumnInfo(name = "is_drop", defaultValue = "0")
    val isDrop: Boolean = false,
    @ColumnInfo(name = "white_remaining_ms_before")
    val whiteRemainingMsBefore: Long,
    @ColumnInfo(name = "black_remaining_ms_before")
    val blackRemainingMsBefore: Long,
    @ColumnInfo(name = "white_remaining_ms_after")
    val whiteRemainingMsAfter: Long,
    @ColumnInfo(name = "black_remaining_ms_after")
    val blackRemainingMsAfter: Long,
)
