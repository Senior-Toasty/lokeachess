package com.lokeachess.core.chess.repertoire

import com.lokeachess.core.chess.catalog.OpeningSummary
import kotlinx.coroutines.flow.Flow

/**
 * Persistent home of the player's repertoires. Kept behind an interface so the screens depend on
 * behaviour rather than on Room, and so a test can hand them a store without a database.
 *
 * Every method runs off the main thread when the implementation does its work on an IO
 * dispatcher. Failures are returned, never thrown: a corrupt row must not crash the screen.
 */
interface RepertoireStore {

    /** All repertoires, default first and then by name. */
    fun observeRepertoires(): Flow<List<Repertoire>>

    /** The saved lines of one repertoire, oldest first. */
    fun observeEntries(repertoireId: Long): Flow<List<RepertoireEntry>>

    suspend fun repertoire(id: Long): Repertoire?

    suspend fun entries(repertoireId: Long): List<RepertoireEntry>

    suspend fun entry(id: Long): RepertoireEntry?

    /** Creates a repertoire; the name must be unique (case-insensitively). */
    suspend fun createRepertoire(
        name: String,
        color: RepertoireColor,
        category: String? = null,
        description: String? = null,
    ): Result<Repertoire>

    suspend fun updateRepertoire(
        id: Long,
        name: String,
        category: String?,
        description: String?,
    ): Result<Unit>

    /** Deletes the repertoire with its lines and their study history. */
    suspend fun deleteRepertoire(id: Long): Result<Unit>

    /** Makes [id] the default of its colour and clears the flag from the others. */
    suspend fun setDefaultRepertoire(id: Long): Result<Unit>

    /** Saves a catalogue opening or variation. The same line twice returns [SaveEntryOutcome.Duplicate]. */
    suspend fun saveCatalogOpening(
        repertoireId: Long,
        opening: OpeningSummary,
        notes: String? = null,
        labels: List<String> = emptyList(),
    ): Result<SaveEntryOutcome>

    /** Saves a line the player entered on the board, with the keys computed from its replay. */
    suspend fun saveCustomLine(
        repertoireId: Long,
        name: String,
        initialFen: String?,
        uciMoves: List<String>,
        posKey: String,
        parentKey: String,
        notes: String? = null,
        labels: List<String> = emptyList(),
    ): Result<SaveEntryOutcome>

    suspend fun updateEntry(
        id: Long,
        name: String? = null,
        notes: String? = null,
        labels: List<String>? = null,
        favourite: Boolean? = null,
    ): Result<Unit>

    /** Moves a line to another repertoire; a line already there is left where it is. */
    suspend fun moveEntry(id: Long, targetRepertoireId: Long): Result<SaveEntryOutcome>

    suspend fun deleteEntry(id: Long): Result<Unit>

    /** Records a study session: the state, the timestamp and the per-entry counter move together. */
    suspend fun recordStudy(entryId: Long, state: StudyState, atEpochMs: Long): Result<Unit>

    suspend fun studyEvents(entryId: Long): List<StudyEvent>

    /**
     * Puts a line back to "not studied": the counters are cleared but the recorded sessions stay
     * as history. This is the player saying the line has not been learned, not a silent wipe.
     */
    suspend fun resetStudy(entryId: Long): Result<Unit>

    suspend fun progress(repertoireId: Long): PreparationProgress

    /**
     * The counts of every repertoire that has at least one saved line, in two queries, for the
     * overview list. A repertoire with no lines has no row; callers default it to
     * [PreparationProgress.EMPTY].
     */
    suspend fun progressOfAll(): Map<Long, PreparationProgress>
}
