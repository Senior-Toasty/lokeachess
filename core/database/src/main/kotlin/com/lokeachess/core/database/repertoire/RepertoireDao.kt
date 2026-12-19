package com.lokeachess.core.database.repertoire

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RepertoireDao {

    @Query("SELECT * FROM repertoires ORDER BY is_default DESC, name COLLATE NOCASE ASC, id ASC")
    fun observeRepertoires(): Flow<List<RepertoireEntity>>

    @Query("SELECT * FROM repertoires WHERE id = :id")
    suspend fun repertoire(id: Long): RepertoireEntity?

    @Query("SELECT * FROM repertoires WHERE name_key = :nameKey LIMIT 1")
    suspend fun repertoireByNameKey(nameKey: String): RepertoireEntity?

    @Insert
    suspend fun insertRepertoire(entity: RepertoireEntity): Long

    @Update
    suspend fun updateRepertoire(entity: RepertoireEntity)

    @Query("DELETE FROM repertoires WHERE id = :id")
    suspend fun deleteRepertoireRow(id: Long)

    @Query("UPDATE repertoires SET is_default = 0, updated_at_epoch_ms = :now WHERE color = :color")
    suspend fun clearDefault(color: String, now: Long)

    @Query("UPDATE repertoires SET is_default = 1, updated_at_epoch_ms = :now WHERE id = :id")
    suspend fun markDefault(id: Long, now: Long)

    @Query("SELECT * FROM repertoire_entries WHERE repertoire_id = :repertoireId ORDER BY created_at_epoch_ms ASC, id ASC")
    fun observeEntries(repertoireId: Long): Flow<List<RepertoireEntryEntity>>

    @Query("SELECT * FROM repertoire_entries WHERE repertoire_id = :repertoireId ORDER BY created_at_epoch_ms ASC, id ASC")
    suspend fun entries(repertoireId: Long): List<RepertoireEntryEntity>

    @Query("SELECT * FROM repertoire_entries WHERE id = :id")
    suspend fun entry(id: Long): RepertoireEntryEntity?

    @Query("SELECT COUNT(*) FROM repertoires WHERE color = :color")
    suspend fun repertoireCountOfColour(color: String): Int

    @Query("SELECT * FROM repertoire_entries WHERE repertoire_id = :repertoireId AND uci = :uci LIMIT 1")
    suspend fun entryByLine(repertoireId: Long, uci: String): RepertoireEntryEntity?

    @Insert
    suspend fun insertEntry(entity: RepertoireEntryEntity): Long

    @Update
    suspend fun updateEntry(entity: RepertoireEntryEntity)

    @Query("DELETE FROM repertoire_entries WHERE id = :id")
    suspend fun deleteEntryRow(id: Long)

    @Query("DELETE FROM repertoire_entries WHERE repertoire_id = :repertoireId")
    suspend fun deleteEntriesOf(repertoireId: Long)

    @Query("UPDATE repertoire_entries SET repertoire_id = :repertoireId, updated_at_epoch_ms = :now WHERE id = :id")
    suspend fun reassignEntry(id: Long, repertoireId: Long, now: Long)

    @Query(
        """
        SELECT repertoire_id AS repertoireId,
               COUNT(*) AS total,
               SUM(CASE WHEN kind = 'CATALOG' THEN 1 ELSE 0 END) AS catalog,
               SUM(CASE WHEN kind = 'CUSTOM' THEN 1 ELSE 0 END) AS custom,
               SUM(CASE WHEN studied_count > 0 THEN 1 ELSE 0 END) AS studied,
               SUM(CASE WHEN is_favourite = 1 THEN 1 ELSE 0 END) AS favourites,
               MAX(last_studied_at_epoch_ms) AS lastStudied
        FROM repertoire_entries
        GROUP BY repertoire_id
        """,
    )
    suspend fun progressCounts(): List<RepertoireProgressCounts>

    @Query(
        """
        SELECT repertoire_id AS repertoireId, study_state AS state, COUNT(*) AS count
        FROM repertoire_entries
        GROUP BY repertoire_id, study_state
        """,
    )
    suspend fun stateCounts(): List<RepertoireStateCount>

    @Query(
        "UPDATE repertoire_entries SET study_state = 'NOT_STUDIED', studied_count = 0, " +
            "last_studied_at_epoch_ms = NULL, updated_at_epoch_ms = :now WHERE id = :id",
    )
    suspend fun resetStudy(id: Long, now: Long)

    @Insert
    suspend fun insertStudyEvent(event: RepertoireStudyEventEntity): Long

    @Query("SELECT * FROM repertoire_study_events WHERE entry_id = :entryId ORDER BY at_epoch_ms ASC, id ASC")
    suspend fun studyEvents(entryId: Long): List<RepertoireStudyEventEntity>

    @Query("SELECT * FROM repertoire_study_events WHERE repertoire_id = :repertoireId ORDER BY at_epoch_ms DESC, id DESC LIMIT :limit")
    suspend fun recentStudyEvents(repertoireId: Long, limit: Int): List<RepertoireStudyEventEntity>

    @Query("UPDATE repertoire_study_events SET repertoire_id = :repertoireId WHERE entry_id = :entryId")
    suspend fun reassignStudyEvents(entryId: Long, repertoireId: Long)

    @Query("DELETE FROM repertoire_study_events WHERE entry_id = :entryId")
    suspend fun deleteStudyEventsOfEntry(entryId: Long)

    @Query("DELETE FROM repertoire_study_events WHERE repertoire_id = :repertoireId")
    suspend fun deleteStudyEventsOfRepertoire(repertoireId: Long)

    /**
     * Removes a repertoire with everything that belongs to it. The child rows are deleted here
     * as well as by the foreign keys, so the result is the same whichever way the pragma is set.
     */
    @Transaction
    suspend fun deleteRepertoireCascade(id: Long) {
        deleteStudyEventsOfRepertoire(id)
        deleteEntriesOf(id)
        deleteRepertoireRow(id)
    }

    @Transaction
    suspend fun deleteEntryCascade(id: Long) {
        deleteStudyEventsOfEntry(id)
        deleteEntryRow(id)
    }

    @Transaction
    suspend fun setDefault(id: Long, color: String, now: Long) {
        clearDefault(color, now)
        markDefault(id, now)
    }

    @Transaction
    suspend fun recordStudy(event: RepertoireStudyEventEntity) {
        val current = entry(event.entryId) ?: return
        updateEntry(
            current.copy(
                studyState = event.state,
                studiedCount = current.studiedCount + 1,
                lastStudiedAtEpochMs = event.atEpochMs,
                updatedAtEpochMs = event.atEpochMs,
            ),
        )
        insertStudyEvent(event)
    }
}
