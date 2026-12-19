package com.lokeachess.core.chess.repertoire

import java.util.Locale

/**
 * Everything a repertoire needs that is not storage: the duplicate key of a line, the tree the
 * saved lines form, the labels the player typed, the preparation counts and the comparison of a
 * played game against the saved lines.
 *
 * Nothing here replays chess: the position keys were computed when the line was saved (from the
 * Rust core's replay), so arranging and comparing lines is pure data work.
 */
object RepertoireLines {

    /** The stored form of a move sequence: lower-case UCI joined by single spaces. */
    fun keyOf(uciMoves: List<String>): String =
        uciMoves.asSequence()
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    /** The moves of a stored `uci` column. */
    fun movesOf(uci: String): List<String> =
        uci.split(' ').filter { it.isNotEmpty() }

    /** A repertoire name as stored in the unique `name_key` column. */
    fun nameKey(name: String): String =
        name.trim().lowercase(Locale.ROOT).replace(WHITESPACE_RUN, " ")

    /** Labels split on commas, trimmed, blank ones dropped, duplicates removed ignoring case. */
    fun parseLabels(labels: List<String>): List<String> = normalise(labels)

    /** The stored form of [labels]: the normalised labels joined by commas. */
    fun formatLabels(labels: List<String>): String = normalise(labels).joinToString(",")

    /** The labels of a stored `labels` column. */
    fun labelsOf(stored: String?): List<String> =
        if (stored.isNullOrBlank()) emptyList() else normalise(stored.split(','))

    /** A typed label line ("Sharp, Main line,, sharp") as labels ("Sharp", "Main line"). */
    fun parseLabelInput(input: String): List<String> = normalise(input.split(','))

    fun parseLabelInput(input: List<String>): List<String> = normalise(input)

    private fun normalise(labels: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        return labels.mapNotNull { label ->
            val trimmed = label.trim().replace(WHITESPACE_RUN, " ")
            if (trimmed.isEmpty()) return@mapNotNull null
            val key = trimmed.lowercase(Locale.ROOT)
            if (!seen.add(key)) null else trimmed
        }
    }

    /**
     * The saved lines arranged by the position they continue. A line is a child of the saved line
     * that reaches its parent position, deepest first; lines whose parent is not saved are roots.
     * Siblings are ordered by move count and then name so the tree is stable.
     */
    fun forest(entries: List<RepertoireEntry>): List<RepertoireNode> {
        if (entries.isEmpty()) return emptyList()
        val byPosition = entries.groupBy { it.posKey }
        val parentOf = mutableMapOf<Long, RepertoireEntry?>()
        entries.forEach { entry ->
            val candidates = byPosition[entry.parentKey].orEmpty()
                .filter { it.id != entry.id && it.moveCount < entry.moveCount }
            parentOf[entry.id] = candidates.maxByOrNull { it.moveCount }
        }
        val children = mutableMapOf<Long, MutableList<RepertoireEntry>>()
        val roots = mutableListOf<RepertoireEntry>()
        entries.forEach { entry ->
            val parent = parentOf[entry.id]
            if (parent == null) roots += entry else children.getOrPut(parent.id) { mutableListOf() } += entry
        }
        val order = compareBy<RepertoireEntry>({ it.moveCount }, { it.name.lowercase(Locale.ROOT) }, { it.id })
        fun build(entry: RepertoireEntry, seen: Set<Long>): RepertoireNode {
            val below = children[entry.id].orEmpty()
                .filter { it.id !in seen }
                .sortedWith(order)
            return RepertoireNode(
                entry = entry,
                children = below.map { build(it, seen + entry.id) },
            )
        }
        return roots.sortedWith(order).map { build(it, emptySet()) }
    }

    /** The preparation counts of one repertoire, from its entries alone. */
    fun progress(repertoireId: Long, entries: List<RepertoireEntry>): PreparationProgress {
        if (entries.isEmpty()) {
            return PreparationProgress.EMPTY.copy(repertoireId = repertoireId)
        }
        val byState = StudyState.entries.associateWith { state ->
            entries.count { it.studyState == state }
        }
        return PreparationProgress(
            repertoireId = repertoireId,
            totalEntries = entries.size,
            catalogEntries = entries.count { it.kind == RepertoireEntryKind.CATALOG },
            customEntries = entries.count { it.kind == RepertoireEntryKind.CUSTOM },
            studiedEntries = entries.count { it.studied },
            favouriteEntries = entries.count { it.isFavourite },
            byState = byState,
            lastStudiedAtEpochMs = entries.mapNotNull { it.lastStudiedAtEpochMs }.maxOrNull(),
        )
    }

    /**
     * Walks [gameMoves] (UCI, from the standard start) against the saved lines. A line stays a
     * candidate while every move so far matches its prefix, so the answer says exactly where the
     * game stopped following the repertoire and which moves the repertoire had there.
     */
    fun compareGame(gameMoves: List<String>, entries: List<RepertoireEntry>): GameComparison {
        val playable = entries.filter { it.initialFen == null && it.uciMoves.isNotEmpty() }
        var candidates = playable
        var deepest: RepertoireEntry? = null
        var matchedPlies = 0
        gameMoves.forEachIndexed { index, played ->
            val next = candidates.filter { it.uciMoves.size > index && it.uciMoves[index] == played }
            if (next.isEmpty()) {
                val offered = candidates
                    .filter { it.uciMoves.size > index }
                    .map { it.uciMoves[index] }
                    .distinct()
                return GameComparison(
                    matchedEntry = deepest,
                    matchedPlies = matchedPlies,
                    leftAtPly = index,
                    playedMoveUci = played,
                    repertoireMoves = offered,
                )
            }
            candidates = next
            matchedPlies = index + 1
            candidates.firstOrNull { it.uciMoves.size == index + 1 }?.let { deepest = it }
        }
        return GameComparison(
            matchedEntry = deepest,
            matchedPlies = matchedPlies,
            leftAtPly = null,
            playedMoveUci = null,
            repertoireMoves = emptyList(),
        )
    }

    /**
     * Entries matching a filter: favourites only, a label, a study state, a text fragment in the
     * name or notes. A null or blank filter keeps everything.
     */
    fun filter(
        entries: List<RepertoireEntry>,
        favouritesOnly: Boolean = false,
        label: String? = null,
        state: StudyState? = null,
        query: String? = null,
    ): List<RepertoireEntry> {
        val labelKey = label?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        val needle = query?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        return entries.filter { entry ->
            (!favouritesOnly || entry.isFavourite) &&
                (labelKey == null || entry.labels.any { it.lowercase(Locale.ROOT) == labelKey }) &&
                (state == null || entry.studyState == state) &&
                (
                    needle == null ||
                        entry.name.lowercase(Locale.ROOT).contains(needle) ||
                        entry.notes.orEmpty().lowercase(Locale.ROOT).contains(needle) ||
                        entry.labels.any { it.lowercase(Locale.ROOT).contains(needle) }
                    )
        }
    }

    private val WHITESPACE_RUN = Regex("\\s+")
}
