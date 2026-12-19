package com.lokeachess.core.database.repertoire

import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.chess.repertoire.PreparationProgress
import com.lokeachess.core.chess.repertoire.Repertoire
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.chess.repertoire.RepertoireEntry
import com.lokeachess.core.chess.repertoire.RepertoireEntryKind
import com.lokeachess.core.chess.repertoire.RepertoireError
import com.lokeachess.core.chess.repertoire.RepertoireLines
import com.lokeachess.core.chess.repertoire.RepertoireStore
import com.lokeachess.core.chess.repertoire.SaveEntryOutcome
import com.lokeachess.core.chess.repertoire.StudyEvent
import com.lokeachess.core.chess.repertoire.StudyState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Room-backed [RepertoireStore]. Each call runs on [ioDispatcher] so the screens never touch the
 * database on the main thread, and every failure is returned as a failed [Result] carrying a
 * [RepertoireError] the player can read.
 */
class RoomRepertoireStore(
    private val dao: RepertoireDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) : RepertoireStore {

    override fun observeRepertoires(): Flow<List<Repertoire>> =
        dao.observeRepertoires().map { rows -> rows.map(RepertoireEntity::toModel) }

    override fun observeEntries(repertoireId: Long): Flow<List<RepertoireEntry>> =
        dao.observeEntries(repertoireId).map { rows -> rows.map(RepertoireEntryEntity::toModel) }

    override suspend fun repertoire(id: Long): Repertoire? = withContext(ioDispatcher) {
        dao.repertoire(id)?.toModel()
    }

    override suspend fun entries(repertoireId: Long): List<RepertoireEntry> =
        withContext(ioDispatcher) {
            dao.entries(repertoireId).map(RepertoireEntryEntity::toModel)
        }

    override suspend fun entry(id: Long): RepertoireEntry? = withContext(ioDispatcher) {
        dao.entry(id)?.toModel()
    }

    override suspend fun createRepertoire(
        name: String,
        color: RepertoireColor,
        category: String?,
        description: String?,
    ): Result<Repertoire> = withContext(ioDispatcher) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext Result.failure(RepertoireError.BlankName)
        val nameKey = RepertoireLines.nameKey(trimmed)
        if (dao.repertoireByNameKey(nameKey) != null) {
            return@withContext Result.failure(RepertoireError.DuplicateName)
        }
        val now = clock()
        val entity = RepertoireEntity(
            name = trimmed,
            nameKey = nameKey,
            color = color.name,
            category = category?.trim()?.takeIf { it.isNotEmpty() },
            description = description?.trim()?.takeIf { it.isNotEmpty() },
            isDefault = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        val id = dao.insertRepertoire(entity)
        val created = entity.copy(id = id).toModel()
        // The first repertoire of a colour becomes that colour's default.
        val isFirstOfColour = countOfColour(color) == 1
        if (isFirstOfColour) dao.setDefault(id, color.name, now)
        Result.success(if (isFirstOfColour) created.copy(isDefault = true) else created)
    }

    private suspend fun countOfColour(color: RepertoireColor): Int =
        dao.repertoireCountOfColour(color.name)

    override suspend fun updateRepertoire(
        id: Long,
        name: String,
        category: String?,
        description: String?,
    ): Result<Unit> = withContext(ioDispatcher) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext Result.failure(RepertoireError.BlankName)
        val current = dao.repertoire(id) ?: return@withContext Result.failure(RepertoireError.NotFound)
        val nameKey = RepertoireLines.nameKey(trimmed)
        val clash = dao.repertoireByNameKey(nameKey)
        if (clash != null && clash.id != id) {
            return@withContext Result.failure(RepertoireError.DuplicateName)
        }
        dao.updateRepertoire(
            current.copy(
                name = trimmed,
                nameKey = nameKey,
                category = category?.trim()?.takeIf { it.isNotEmpty() },
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                updatedAtEpochMs = clock(),
            ),
        )
        Result.success(Unit)
    }

    override suspend fun deleteRepertoire(id: Long): Result<Unit> = withContext(ioDispatcher) {
        if (dao.repertoire(id) == null) return@withContext Result.failure(RepertoireError.NotFound)
        dao.deleteRepertoireCascade(id)
        Result.success(Unit)
    }

    override suspend fun setDefaultRepertoire(id: Long): Result<Unit> = withContext(ioDispatcher) {
        val current = dao.repertoire(id) ?: return@withContext Result.failure(RepertoireError.NotFound)
        dao.setDefault(id, current.color, clock())
        Result.success(Unit)
    }

    override suspend fun saveCatalogOpening(
        repertoireId: Long,
        opening: OpeningSummary,
        notes: String?,
        labels: List<String>,
    ): Result<SaveEntryOutcome> = withContext(ioDispatcher) {
        if (dao.repertoire(repertoireId) == null) {
            return@withContext Result.failure(RepertoireError.NotFound)
        }
        val uci = RepertoireLines.keyOf(opening.uciMoves)
        dao.entryByLine(repertoireId, uci)?.let { existing ->
            return@withContext Result.success(SaveEntryOutcome.Duplicate(existing.toModel()))
        }
        val now = clock()
        val entity = RepertoireEntryEntity(
            repertoireId = repertoireId,
            kind = RepertoireEntryKind.CATALOG.name,
            openingId = opening.id,
            eco = opening.eco,
            name = opening.name,
            initialFen = null,
            uci = uci,
            posKey = opening.posKey,
            parentKey = opening.parentKey,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            labels = RepertoireLines.formatLabels(labels),
            isFavourite = false,
            studyState = StudyState.NOT_STUDIED.name,
            studiedCount = 0,
            lastStudiedAtEpochMs = null,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        val id = dao.insertEntry(entity)
        touchRepertoire(repertoireId, now)
        Result.success(SaveEntryOutcome.Saved(entity.copy(id = id).toModel()))
    }

    override suspend fun saveCustomLine(
        repertoireId: Long,
        name: String,
        initialFen: String?,
        uciMoves: List<String>,
        posKey: String,
        parentKey: String,
        notes: String?,
        labels: List<String>,
    ): Result<SaveEntryOutcome> = withContext(ioDispatcher) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext Result.failure(RepertoireError.BlankName)
        val uci = RepertoireLines.keyOf(uciMoves)
        if (uci.isEmpty()) return@withContext Result.failure(RepertoireError.EmptyLine)
        if (dao.repertoire(repertoireId) == null) {
            return@withContext Result.failure(RepertoireError.NotFound)
        }
        dao.entryByLine(repertoireId, uci)?.let { existing ->
            return@withContext Result.success(SaveEntryOutcome.Duplicate(existing.toModel()))
        }
        val now = clock()
        val entity = RepertoireEntryEntity(
            repertoireId = repertoireId,
            kind = RepertoireEntryKind.CUSTOM.name,
            openingId = null,
            eco = null,
            name = trimmed,
            initialFen = initialFen?.trim()?.takeIf { it.isNotEmpty() },
            uci = uci,
            posKey = posKey,
            parentKey = parentKey,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            labels = RepertoireLines.formatLabels(labels),
            isFavourite = false,
            studyState = StudyState.NOT_STUDIED.name,
            studiedCount = 0,
            lastStudiedAtEpochMs = null,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        val id = dao.insertEntry(entity)
        touchRepertoire(repertoireId, now)
        Result.success(SaveEntryOutcome.Saved(entity.copy(id = id).toModel()))
    }

    override suspend fun updateEntry(
        id: Long,
        name: String?,
        notes: String?,
        labels: List<String>?,
        favourite: Boolean?,
    ): Result<Unit> = withContext(ioDispatcher) {
        val current = dao.entry(id) ?: return@withContext Result.failure(RepertoireError.NotFound)
        val trimmedName = name?.trim()
        if (trimmedName != null && trimmedName.isEmpty()) {
            return@withContext Result.failure(RepertoireError.BlankLineName)
        }
        dao.updateEntry(
            current.copy(
                name = trimmedName ?: current.name,
                notes = if (notes != null) notes.trim().takeIf { it.isNotEmpty() } else current.notes,
                labels = labels?.let(RepertoireLines::formatLabels) ?: current.labels,
                isFavourite = favourite ?: current.isFavourite,
                updatedAtEpochMs = clock(),
            ),
        )
        Result.success(Unit)
    }

    override suspend fun moveEntry(
        id: Long,
        targetRepertoireId: Long,
    ): Result<SaveEntryOutcome> = withContext(ioDispatcher) {
        val current = dao.entry(id) ?: return@withContext Result.failure(RepertoireError.NotFound)
        if (current.repertoireId == targetRepertoireId) {
            return@withContext Result.failure(RepertoireError.SameRepertoire)
        }
        if (dao.repertoire(targetRepertoireId) == null) {
            return@withContext Result.failure(RepertoireError.NotFound)
        }
        dao.entryByLine(targetRepertoireId, current.uci)?.let { existing ->
            return@withContext Result.success(SaveEntryOutcome.Duplicate(existing.toModel()))
        }
        val now = clock()
        dao.reassignEntry(id, targetRepertoireId, now)
        dao.reassignStudyEvents(id, targetRepertoireId)
        touchRepertoire(current.repertoireId, now)
        touchRepertoire(targetRepertoireId, now)
        Result.success(SaveEntryOutcome.Saved(current.copy(repertoireId = targetRepertoireId).toModel()))
    }

    override suspend fun deleteEntry(id: Long): Result<Unit> = withContext(ioDispatcher) {
        val current = dao.entry(id) ?: return@withContext Result.failure(RepertoireError.NotFound)
        dao.deleteEntryCascade(id)
        touchRepertoire(current.repertoireId, clock())
        Result.success(Unit)
    }

    override suspend fun recordStudy(
        entryId: Long,
        state: StudyState,
        atEpochMs: Long,
    ): Result<Unit> = withContext(ioDispatcher) {
        val current = dao.entry(entryId) ?: return@withContext Result.failure(RepertoireError.NotFound)
        dao.recordStudy(
            RepertoireStudyEventEntity(
                entryId = entryId,
                repertoireId = current.repertoireId,
                state = state.name,
                atEpochMs = atEpochMs,
            ),
        )
        Result.success(Unit)
    }

    override suspend fun studyEvents(entryId: Long): List<StudyEvent> = withContext(ioDispatcher) {
        dao.studyEvents(entryId).map { row ->
            StudyEvent(
                id = row.id,
                entryId = row.entryId,
                repertoireId = row.repertoireId,
                state = row.state.toStudyState(),
                atEpochMs = row.atEpochMs,
            )
        }
    }

    override suspend fun resetStudy(entryId: Long): Result<Unit> = withContext(ioDispatcher) {
        if (dao.entry(entryId) == null) return@withContext Result.failure(RepertoireError.NotFound)
        dao.resetStudy(entryId, clock())
        Result.success(Unit)
    }

    override suspend fun progressOfAll(): Map<Long, PreparationProgress> =
        withContext(ioDispatcher) {
            val states = dao.stateCounts().groupBy { it.repertoireId }
            dao.progressCounts().associate { row ->
                val byState = StudyState.entries.associateWith { state ->
                    states[row.repertoireId].orEmpty()
                        .firstOrNull { it.state == state.name }?.count ?: 0
                }
                row.repertoireId to PreparationProgress(
                    repertoireId = row.repertoireId,
                    totalEntries = row.total,
                    catalogEntries = row.catalog,
                    customEntries = row.custom,
                    studiedEntries = row.studied,
                    favouriteEntries = row.favourites,
                    byState = byState,
                    lastStudiedAtEpochMs = row.lastStudied,
                )
            }
        }

    override suspend fun progress(repertoireId: Long): PreparationProgress = withContext(ioDispatcher) {
        val entries = dao.entries(repertoireId).map(RepertoireEntryEntity::toModel)
        RepertoireLines.progress(repertoireId, entries)
    }

    private suspend fun touchRepertoire(id: Long, now: Long) {
        val repertoire = dao.repertoire(id) ?: return
        dao.updateRepertoire(repertoire.copy(updatedAtEpochMs = now))
    }
}

private fun RepertoireEntity.toModel(): Repertoire = Repertoire(
    id = id,
    name = name,
    color = color.toRepertoireColor(),
    category = category,
    description = description,
    isDefault = isDefault,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun RepertoireEntryEntity.toModel(): RepertoireEntry = RepertoireEntry(
    id = id,
    repertoireId = repertoireId,
    kind = kind.toEntryKind(),
    openingId = openingId,
    eco = eco,
    name = name,
    initialFen = initialFen,
    uciMoves = RepertoireLines.movesOf(uci),
    posKey = posKey,
    parentKey = parentKey,
    notes = notes,
    labels = RepertoireLines.labelsOf(labels),
    isFavourite = isFavourite,
    studyState = studyState.toStudyState(),
    studiedCount = studiedCount,
    lastStudiedAtEpochMs = lastStudiedAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun String.toRepertoireColor(): RepertoireColor =
    runCatching { RepertoireColor.valueOf(this) }.getOrDefault(RepertoireColor.WHITE)

private fun String.toEntryKind(): RepertoireEntryKind =
    runCatching { RepertoireEntryKind.valueOf(this) }.getOrDefault(RepertoireEntryKind.CUSTOM)

private fun String.toStudyState(): StudyState =
    runCatching { StudyState.valueOf(this) }.getOrDefault(StudyState.NOT_STUDIED)
