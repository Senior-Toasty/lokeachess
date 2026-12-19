package com.lokeachess.core.database.repertoire

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A player's repertoire. `name_key` holds the trimmed lower-case name so two repertoires cannot
 * share a name by case alone; it is the unique index rather than `name` so the typed spelling is
 * kept for display.
 */
@Entity(
    tableName = "repertoires",
    indices = [
        Index(value = ["name_key"], unique = true),
        Index(value = ["color"]),
    ],
)
data class RepertoireEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "name_key") val nameKey: String,
    @ColumnInfo(name = "color") val color: String,
    @ColumnInfo(name = "category") val category: String?,
    @ColumnInfo(name = "description") val description: String?,
    @ColumnInfo(name = "is_default") val isDefault: Boolean,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)

/**
 * One saved line. The unique index on `(repertoire_id, uci)` is the duplicate guard: the same
 * move sequence cannot be saved twice into one repertoire, while the same opening may live in a
 * White and a Black repertoire at once. Deleting the repertoire deletes its lines.
 */
@Entity(
    tableName = "repertoire_entries",
    foreignKeys = [
        ForeignKey(
            entity = RepertoireEntity::class,
            parentColumns = ["id"],
            childColumns = ["repertoire_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["repertoire_id", "uci"], unique = true),
        Index(value = ["repertoire_id"]),
        Index(value = ["pos_key"]),
        Index(value = ["repertoire_id", "is_favourite"]),
    ],
)
data class RepertoireEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "repertoire_id") val repertoireId: Long,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "opening_id") val openingId: Long?,
    @ColumnInfo(name = "eco") val eco: String?,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "initial_fen") val initialFen: String?,
    @ColumnInfo(name = "uci") val uci: String,
    @ColumnInfo(name = "pos_key") val posKey: String,
    @ColumnInfo(name = "parent_key") val parentKey: String,
    @ColumnInfo(name = "notes") val notes: String?,
    @ColumnInfo(name = "labels") val labels: String,
    @ColumnInfo(name = "is_favourite") val isFavourite: Boolean,
    @ColumnInfo(name = "study_state") val studyState: String,
    @ColumnInfo(name = "studied_count") val studiedCount: Int,
    @ColumnInfo(name = "last_studied_at_epoch_ms") val lastStudiedAtEpochMs: Long?,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)

/**
 * Append-only study history. `repertoire_id` is copied here so the history of a repertoire is one
 * indexed range query, and both foreign keys cascade so deleting a line or a repertoire cannot
 * leave orphans behind.
 */
@Entity(
    tableName = "repertoire_study_events",
    foreignKeys = [
        ForeignKey(
            entity = RepertoireEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entry_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = RepertoireEntity::class,
            parentColumns = ["id"],
            childColumns = ["repertoire_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["entry_id"]),
        Index(value = ["repertoire_id", "at_epoch_ms"]),
    ],
)
data class RepertoireStudyEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: Long,
    @ColumnInfo(name = "repertoire_id") val repertoireId: Long,
    @ColumnInfo(name = "state") val state: String,
    @ColumnInfo(name = "at_epoch_ms") val atEpochMs: Long,
)
