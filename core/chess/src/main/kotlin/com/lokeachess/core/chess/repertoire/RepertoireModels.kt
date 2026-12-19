package com.lokeachess.core.chess.repertoire

/** The side a repertoire is prepared for. */
enum class RepertoireColor { WHITE, BLACK }

/** Whether an entry points at a catalogue row or at a line the player wrote. */
enum class RepertoireEntryKind { CATALOG, CUSTOM }

/** How far the player has got with one saved line. Only the player moves this forward. */
enum class StudyState { NOT_STUDIED, LEARNING, PRACTICED, CONFIDENT }

/**
 * A player's repertoire. [category] is free text so the owner can group repertoires by style or
 * purpose ("Main", "Blitz", "vs 1... e5"); nothing is predefined.
 */
data class Repertoire(
    val id: Long,
    val name: String,
    val color: RepertoireColor,
    val category: String?,
    val description: String?,
    val isDefault: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    val displayCategory: String get() = category?.takeIf { it.isNotBlank() } ?: "Uncategorised"
}

/**
 * One line saved in a repertoire: a catalogue opening/variation or a custom line.
 *
 * [posKey] and [parentKey] are the position keys of the position the line reaches and of the
 * position one ply before it, so the lines of a repertoire can be arranged as a tree without
 * replaying anything at display time.
 */
data class RepertoireEntry(
    val id: Long,
    val repertoireId: Long,
    val kind: RepertoireEntryKind,
    /** Catalogue row this entry came from, null for a custom line. */
    val openingId: Long?,
    val eco: String?,
    val name: String,
    /** Starting position for a custom line; null means the standard start. */
    val initialFen: String?,
    val uciMoves: List<String>,
    val posKey: String,
    val parentKey: String,
    val notes: String?,
    val labels: List<String>,
    val isFavourite: Boolean,
    val studyState: StudyState,
    val studiedCount: Int,
    val lastStudiedAtEpochMs: Long?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    val moveCount: Int get() = uciMoves.size

    /** The move sequence as the stored `uci` column, i.e. the duplicate key of a repertoire. */
    val lineKey: String get() = RepertoireLines.keyOf(uciMoves)

    val studied: Boolean get() = studiedCount > 0 || lastStudiedAtEpochMs != null
}

/** One recorded study session, kept so "last studied" is history and not a derived guess. */
data class StudyEvent(
    val id: Long,
    val entryId: Long,
    val repertoireId: Long,
    val state: StudyState,
    val atEpochMs: Long,
)

/**
 * Preparation state of a repertoire, counted from the entries and the study history. Every
 * number here is something the player did: nothing is estimated or filled in.
 */
data class PreparationProgress(
    val repertoireId: Long,
    val totalEntries: Int,
    val catalogEntries: Int,
    val customEntries: Int,
    /** Entries the player has studied at least once. */
    val studiedEntries: Int,
    val favouriteEntries: Int,
    val byState: Map<StudyState, Int>,
    val lastStudiedAtEpochMs: Long?,
) {
    /** Share of the saved lines that have been studied at least once. */
    val studiedPercent: Int
        get() = if (totalEntries == 0) 0 else (studiedEntries * 100) / totalEntries

    val confidentEntries: Int get() = byState[StudyState.CONFIDENT] ?: 0

    companion object {
        val EMPTY = PreparationProgress(
            repertoireId = 0,
            totalEntries = 0,
            catalogEntries = 0,
            customEntries = 0,
            studiedEntries = 0,
            favouriteEntries = 0,
            byState = StudyState.entries.associateWith { 0 },
            lastStudiedAtEpochMs = null,
        )
    }
}

/** One node of the line tree: a saved line and the saved lines that continue it. */
data class RepertoireNode(
    val entry: RepertoireEntry,
    val children: List<RepertoireNode>,
) {
    /** Depth-first list of every entry below this node. */
    fun flatten(): List<RepertoireEntry> = buildList {
        add(entry)
        children.forEach { addAll(it.flatten()) }
    }
}

/** The result of saving a line, so the caller can say "already saved" instead of duplicating. */
sealed interface SaveEntryOutcome {
    data class Saved(val entry: RepertoireEntry) : SaveEntryOutcome

    /** The same move sequence is already in this repertoire. */
    data class Duplicate(val existing: RepertoireEntry) : SaveEntryOutcome
}

/** How a played game follows the saved lines. */
data class GameComparison(
    /** The deepest saved line the game followed exactly, if any. */
    val matchedEntry: RepertoireEntry?,
    /** Plies played while still inside at least one saved line. */
    val matchedPlies: Int,
    /** Index of the first move that left every saved line, null when the game stayed in. */
    val leftAtPly: Int?,
    /** The move played at [leftAtPly]. */
    val playedMoveUci: String?,
    /** Moves the repertoire offers at the position where the game left it. */
    val repertoireMoves: List<String>,
) {
    val stayedInRepertoire: Boolean get() = leftAtPly == null
}
