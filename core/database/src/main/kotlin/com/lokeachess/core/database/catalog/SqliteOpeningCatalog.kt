package com.lokeachess.core.database.catalog

import android.content.Context
import android.database.Cursor
import com.lokeachess.core.chess.catalog.EcoVolumeSummary
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningEntry
import com.lokeachess.core.chess.catalog.OpeningFamilySummary
import com.lokeachess.core.chess.catalog.OpeningPositionMatch
import com.lokeachess.core.chess.catalog.OpeningSearch
import com.lokeachess.core.chess.catalog.OpeningSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.Closeable
import java.io.File

/**
 * Read-only accessor for `assets/data/chess_openings.db`, shipped as `chess_openings.db.xz`.
 *
 * The table is `openings(id, eco, eco_volume, family, variation, name, pgn, uci, epd, plies,
 * pos_key, parent_key, search_key)`; only `eco, name, pgn, uci, epd` are read here, so the
 * derived columns the generator adds stay invisible to callers until something needs them.
 * `epd` is the exact position (en passant square included) and `pos_key` the en-passant-free
 * equivalence key used for recognition.
 */
class SqliteOpeningCatalog private constructor(
    private val opener: ReadOnlyAssetDatabaseOpener,
) : OpeningCatalog, Closeable {

    constructor(
        context: Context,
        assetPath: String = DEFAULT_ASSET_PATH,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        ReadOnlyAssetDatabaseOpener(
            context = context.applicationContext,
            assetPath = assetPath,
            ioDispatcher = ioDispatcher,
        ),
    )

    constructor(
        databaseFile: File,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        ReadOnlyAssetDatabaseOpener(
            directFile = databaseFile,
            ioDispatcher = ioDispatcher,
        ),
    )

    override suspend fun allOpenings(): Result<List<OpeningEntry>> =
        opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT eco, name, pgn, uci, epd FROM openings ORDER BY eco ASC, name ASC",
                emptyArray(),
            ).use { cursor ->
                readEntries(cursor)
            }
        }

    override suspend fun searchOpenings(
        query: String,
        limit: Int,
    ): Result<List<OpeningEntry>> {
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return opener.withReadableDatabase { db ->
                db.rawQuery(
                    "SELECT eco, name, pgn, uci, epd FROM openings ORDER BY eco ASC, name ASC LIMIT ?",
                    arrayOf(safeLimit.toString()),
                ).use { cursor ->
                    readEntries(cursor)
                }
            }
        }

        val escaped = "%${ReadOnlyAssetDatabaseOpener.escapeLikePattern(trimmed)}%"
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT eco, name, pgn, uci, epd FROM openings " +
                    "WHERE eco LIKE ? ESCAPE '\\' COLLATE NOCASE " +
                    "OR name LIKE ? ESCAPE '\\' COLLATE NOCASE " +
                    "OR pgn LIKE ? ESCAPE '\\' COLLATE NOCASE " +
                    "ORDER BY CASE WHEN eco LIKE ? ESCAPE '\\' COLLATE NOCASE THEN 0 ELSE 1 END, " +
                    "LENGTH(uci) ASC, eco ASC, name ASC LIMIT ?",
                arrayOf(escaped, escaped, escaped, escaped, safeLimit.toString()),
            ).use { cursor ->
                readEntries(cursor)
            }
        }
    }

    override suspend fun findByEco(
        eco: String,
        limit: Int,
    ): Result<List<OpeningEntry>> {
        val normalizedEco = eco.trim().uppercase()
        if (normalizedEco.isEmpty()) {
            return Result.success(emptyList())
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val prefix = "${ReadOnlyAssetDatabaseOpener.escapeLikePattern(normalizedEco)}%"
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT eco, name, pgn, uci, epd FROM openings " +
                    "WHERE eco LIKE ? ESCAPE '\\' COLLATE NOCASE " +
                    "ORDER BY eco ASC, LENGTH(uci) ASC, name ASC LIMIT ?",
                arrayOf(prefix, safeLimit.toString()),
            ).use { cursor ->
                readEntries(cursor)
            }
        }
    }

    override suspend fun findByEpd(
        epd: String,
        limit: Int,
    ): Result<List<OpeningEntry>> {
        val normalizedEpd = epd.trim()
            .split(WHITESPACE_REGEX)
            .filter { it.isNotEmpty() }
            .take(4)
            .joinToString(" ")
        if (normalizedEpd.isEmpty()) {
            return Result.success(emptyList())
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT eco, name, pgn, uci, epd FROM openings " +
                    "WHERE epd = ? " +
                    "ORDER BY LENGTH(uci) ASC, eco ASC, name ASC LIMIT ?",
                arrayOf(normalizedEpd, safeLimit.toString()),
            ).use { cursor ->
                readEntries(cursor)
            }
        }
    }

    override suspend fun findByUciPrefix(
        movesUci: List<String>,
        limit: Int,
    ): Result<List<OpeningEntry>> {
        val normalizedMoves = movesUci.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        if (normalizedMoves.isEmpty()) {
            return searchOpenings(query = "", limit = safeLimit)
        }
        val prefix = normalizedMoves.joinToString(" ")
        val childPrefix = "${ReadOnlyAssetDatabaseOpener.escapeLikePattern(prefix)} %"
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT eco, name, pgn, uci, epd FROM openings " +
                    "WHERE uci = ? OR uci LIKE ? ESCAPE '\\' " +
                    "ORDER BY LENGTH(uci) ASC, eco ASC, name ASC LIMIT ?",
                arrayOf(prefix, childPrefix, safeLimit.toString()),
            ).use { cursor ->
                readEntries(cursor)
            }
        }
    }

    override suspend fun findByPositionKeys(
        posKeys: List<String>,
        limit: Int,
    ): Result<List<OpeningPositionMatch>> {
        val keys = posKeys.map { it.trim().lowercase() }.filter { POS_KEY.matches(it) }.distinct()
        if (keys.isEmpty()) {
            return Result.success(emptyList())
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        // Hex literals, not bound parameters: only validated keys reach the SQL text, and
        // `pos_key IN (...)` keeps the index search.
        val literals = keys.joinToString(",") { "X'$it'" }
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT hex(pos_key) AS pos_key, eco, name, pgn, uci, epd, plies FROM openings " +
                    "WHERE pos_key IN ($literals) " +
                    "ORDER BY plies ASC, eco ASC, name ASC LIMIT ?",
                arrayOf(safeLimit.toString()),
            ).use { cursor ->
                readPositionMatches(cursor)
            }
        }
    }

    override suspend fun searchCatalogue(
        query: String,
        limit: Int,
        offset: Int,
    ): Result<List<OpeningSummary>> {
        val ecoPrefix = OpeningSearch.ecoPrefix(query)
        // One letter is a volume, never a name fragment: "B" must not also return every row
        // whose name happens to contain a b.
        val folded = if (ecoPrefix != null && ecoPrefix.length == 1) "" else OpeningSearch.fold(query)
        val compact = folded.replace(" ", "")
        if (folded.isEmpty() && ecoPrefix == null) {
            return Result.success(emptyList())
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)
        val args = SqlArgs()
        val conditions = mutableListOf<String>()
        val ranks = mutableListOf<String>()

        if (folded.isNotEmpty()) {
            // The fold leaves only letters, digits and single spaces, so nothing in these
            // patterns can act as a wildcard and no escaping is needed.
            conditions += "search_key LIKE ${args.add("%$folded%")}"
            // A second pass without spaces catches punctuation and spacing differences:
            // "anderssens" and "anderssen s" are the same query here.
            conditions += "REPLACE(search_key, ' ', '') LIKE ${args.add("%$compact%")}"
            ranks += "WHEN search_key = ${args.add(folded)} THEN 0"
            ranks += "WHEN search_key LIKE ${args.add("$folded%")} THEN 1"
            ranks += "WHEN REPLACE(search_key, ' ', '') LIKE ${args.add("$compact%")} THEN 1"
            ranks += "WHEN search_key LIKE ${args.add("% $folded%")} THEN 2"
        }
        if (ecoPrefix != null) {
            val (lower, upper) = OpeningSearch.ecoRange(ecoPrefix)
            conditions += "eco >= ${args.add(lower)} AND eco <= ${args.add(upper)}"
            ranks += "WHEN eco = ${args.add(ecoPrefix)} THEN 0"
            ranks += "WHEN eco >= ${args.add(lower)} AND eco <= ${args.add(upper)} THEN 2"
        }

        val sql = buildString {
            append("SELECT ").append(SUMMARY_COLUMNS).append(" FROM openings WHERE ")
            append(conditions.joinToString(" OR ") { "($it)" })
            append(" ORDER BY CASE ")
            append(ranks.joinToString(" "))
            append(" ELSE 3 END, plies ASC, eco ASC, name ASC LIMIT ")
            append(args.add(safeLimit.toString()))
            append(" OFFSET ")
            append(args.add(safeOffset.toString()))
        }
        return opener.withReadableDatabase { db ->
            db.rawQuery(sql, args.toArray()).use { cursor -> readSummaries(cursor) }
        }
    }

    override suspend fun ecoVolumes(): Result<List<EcoVolumeSummary>> =
        opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT eco_volume, COUNT(*) AS opening_count, COUNT(DISTINCT family) AS family_count " +
                    "FROM openings GROUP BY eco_volume ORDER BY eco_volume ASC",
                emptyArray(),
            ).use { cursor ->
                val volumeIdx = cursor.getColumnIndex("eco_volume")
                val countIdx = cursor.getColumnIndex("opening_count")
                val familyIdx = cursor.getColumnIndex("family_count")
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            EcoVolumeSummary(
                                volume = cursor.getString(volumeIdx)?.trim().orEmpty(),
                                openingCount = cursor.getInt(countIdx),
                                familyCount = cursor.getInt(familyIdx),
                            ),
                        )
                    }
                }
            }
        }

    override suspend fun families(
        volume: String?,
        limit: Int,
        offset: Int,
    ): Result<List<OpeningFamilySummary>> {
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)
        val normalizedVolume = volume?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val filter = if (normalizedVolume == null) "" else "WHERE eco_volume = ? "
        val args = buildList {
            if (normalizedVolume != null) add(normalizedVolume)
            add(safeLimit.toString())
            add(safeOffset.toString())
        }.toTypedArray()
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT family, eco_volume, MIN(eco) AS eco, COUNT(*) AS opening_count, " +
                    "SUM(CASE WHEN variation IS NULL THEN 0 ELSE 1 END) AS variation_count " +
                    "FROM openings $filter" +
                    "GROUP BY family ORDER BY family COLLATE NOCASE ASC LIMIT ? OFFSET ?",
                args,
            ).use { cursor ->
                val familyIdx = cursor.getColumnIndex("family")
                val volumeIdx = cursor.getColumnIndex("eco_volume")
                val ecoIdx = cursor.getColumnIndex("eco")
                val countIdx = cursor.getColumnIndex("opening_count")
                val variationIdx = cursor.getColumnIndex("variation_count")
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            OpeningFamilySummary(
                                family = cursor.getString(familyIdx)?.trim().orEmpty(),
                                eco = cursor.getString(ecoIdx)?.trim().orEmpty(),
                                ecoVolume = cursor.getString(volumeIdx)?.trim().orEmpty(),
                                openingCount = cursor.getInt(countIdx),
                                variationCount = cursor.getInt(variationIdx),
                            ),
                        )
                    }
                }
            }
        }
    }

    override suspend fun familyOpenings(
        family: String,
        limit: Int,
        offset: Int,
    ): Result<List<OpeningSummary>> {
        val normalizedFamily = family.trim()
        if (normalizedFamily.isEmpty()) {
            return Result.success(emptyList())
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT $SUMMARY_COLUMNS FROM openings WHERE family = ? " +
                    "ORDER BY plies ASC, eco ASC, name ASC LIMIT ? OFFSET ?",
                arrayOf(normalizedFamily, safeLimit.toString(), safeOffset.toString()),
            ).use { cursor ->
                readSummaries(cursor)
            }
        }
    }

    override suspend fun openingById(id: Long): Result<OpeningSummary?> =
        opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT $SUMMARY_COLUMNS FROM openings WHERE id = ?",
                arrayOf(id.toString()),
            ).use { cursor ->
                readSummaries(cursor).firstOrNull()
            }
        }

    override suspend fun openingByMoves(movesUci: List<String>): Result<OpeningSummary?> {
        val moves = movesUci.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (moves.isEmpty()) {
            return Result.success(null)
        }
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT $SUMMARY_COLUMNS FROM openings WHERE uci = ? LIMIT 1",
                arrayOf(moves.joinToString(" ")),
            ).use { cursor ->
                readSummaries(cursor).firstOrNull()
            }
        }
    }

    override suspend fun openingsAtPosition(
        posKey: String,
        limit: Int,
    ): Result<List<OpeningSummary>> = summariesByKey(POS_KEY_COLUMN, posKey, limit)

    override suspend fun openingsAfterPosition(
        posKey: String,
        limit: Int,
    ): Result<List<OpeningSummary>> = summariesByKey("parent_key", posKey, limit)

    private suspend fun summariesByKey(
        column: String,
        posKey: String,
        limit: Int,
    ): Result<List<OpeningSummary>> {
        val key = posKey.trim().lowercase()
        if (!POS_KEY.matches(key)) {
            return Result.success(emptyList())
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        // A hex literal, not a bound parameter: only a validated key reaches the SQL text and
        // the lookup stays an index search on the blob column.
        return opener.withReadableDatabase { db ->
            db.rawQuery(
                "SELECT $SUMMARY_COLUMNS FROM openings WHERE $column = X'$key' " +
                    "ORDER BY plies ASC, eco ASC, name ASC LIMIT ?",
                arrayOf(safeLimit.toString()),
            ).use { cursor ->
                readSummaries(cursor)
            }
        }
    }

    private fun readSummaries(cursor: Cursor): List<OpeningSummary> {
        val idIdx = cursor.getColumnIndex("id")
        val ecoIdx = cursor.getColumnIndex("eco")
        val volumeIdx = cursor.getColumnIndex("eco_volume")
        val familyIdx = cursor.getColumnIndex("family")
        val variationIdx = cursor.getColumnIndex("variation")
        val nameIdx = cursor.getColumnIndex("name")
        val pgnIdx = cursor.getColumnIndex("pgn")
        val uciIdx = cursor.getColumnIndex("uci")
        val epdIdx = cursor.getColumnIndex("epd")
        val pliesIdx = cursor.getColumnIndex("plies")
        val posKeyIdx = cursor.getColumnIndex("pos_key")
        val parentKeyIdx = cursor.getColumnIndex("parent_key")
        val summaries = ArrayList<OpeningSummary>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            val name = cursor.getString(nameIdx)?.trim().orEmpty()
            val rawUci = cursor.getString(uciIdx)?.trim().orEmpty()
            val epd = cursor.getString(epdIdx)?.trim().orEmpty()
            if (name.isEmpty() || rawUci.isEmpty() || epd.isEmpty()) continue
            val uciList = rawUci.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
            if (uciList.isEmpty()) continue
            summaries += OpeningSummary(
                id = cursor.getLong(idIdx),
                eco = cursor.getString(ecoIdx)?.trim().orEmpty(),
                ecoVolume = cursor.getString(volumeIdx)?.trim().orEmpty(),
                family = cursor.getString(familyIdx)?.trim().orEmpty(),
                variation = if (cursor.isNull(variationIdx)) null else cursor.getString(variationIdx)?.trim(),
                name = name,
                pgn = cursor.getString(pgnIdx)?.trim().orEmpty(),
                uciMoves = uciList,
                epd = epd,
                plies = if (cursor.isNull(pliesIdx)) uciList.size else cursor.getInt(pliesIdx),
                posKey = cursor.getString(posKeyIdx)?.lowercase().orEmpty(),
                parentKey = cursor.getString(parentKeyIdx)?.lowercase().orEmpty(),
            )
        }
        return summaries
    }

    override fun close() {
        opener.close()
    }

    /** Positional parameters in the order they are written, so the SQL stays readable. */
    private class SqlArgs {
        private val values = mutableListOf<String>()

        fun add(value: String): String {
            values += value
            return "?${values.size}"
        }

        fun toArray(): Array<String> = values.toTypedArray()
    }

    private fun readPositionMatches(cursor: Cursor): List<OpeningPositionMatch> {
        val keyIdx = cursor.getColumnIndex("pos_key")
        val ecoIdx = cursor.getColumnIndex("eco")
        val nameIdx = cursor.getColumnIndex("name")
        val pgnIdx = cursor.getColumnIndex("pgn")
        val uciIdx = cursor.getColumnIndex("uci")
        val epdIdx = cursor.getColumnIndex("epd")
        val pliesIdx = cursor.getColumnIndex("plies")
        val matches = ArrayList<OpeningPositionMatch>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            val name = cursor.getString(nameIdx)?.trim().orEmpty()
            val rawUci = cursor.getString(uciIdx)?.trim().orEmpty()
            val epd = cursor.getString(epdIdx)?.trim().orEmpty()
            if (name.isEmpty() || rawUci.isEmpty() || epd.isEmpty()) continue
            val uciList = rawUci.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
            if (uciList.isEmpty()) continue
            matches += OpeningPositionMatch(
                posKey = cursor.getString(keyIdx)?.lowercase().orEmpty(),
                eco = cursor.getString(ecoIdx)?.trim().orEmpty(),
                name = name,
                pgn = cursor.getString(pgnIdx)?.trim().orEmpty(),
                uciMoves = uciList,
                epd = epd,
                plies = if (cursor.isNull(pliesIdx)) uciList.size else cursor.getInt(pliesIdx),
            )
        }
        return matches
    }

    private fun readEntries(cursor: Cursor): List<OpeningEntry> {
        val entries = ArrayList<OpeningEntry>(cursor.count.coerceAtLeast(0))
        val ecoIdx = cursor.getColumnIndex("eco")
        val nameIdx = cursor.getColumnIndex("name")
        val pgnIdx = cursor.getColumnIndex("pgn")
        val uciIdx = cursor.getColumnIndex("uci")
        val epdIdx = cursor.getColumnIndex("epd")

        while (cursor.moveToNext()) {
            val eco = if (ecoIdx >= 0 && !cursor.isNull(ecoIdx)) cursor.getString(ecoIdx) else ""
            val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else ""
            val pgn = if (pgnIdx >= 0 && !cursor.isNull(pgnIdx)) cursor.getString(pgnIdx) else ""
            val rawUci = if (uciIdx >= 0 && !cursor.isNull(uciIdx)) cursor.getString(uciIdx) else ""
            val epd = if (epdIdx >= 0 && !cursor.isNull(epdIdx)) cursor.getString(epdIdx) else ""
            if (name.isBlank() || rawUci.isBlank() || epd.isBlank()) {
                continue
            }
            val uciList = rawUci.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
            if (uciList.isEmpty()) continue
            entries += OpeningEntry(
                eco = eco.trim(),
                name = name.trim(),
                pgn = pgn.trim(),
                uciMoves = uciList,
                epd = epd.trim(),
            )
        }
        return entries
    }

    companion object {
        const val DEFAULT_ASSET_PATH = "data/chess_openings.db"
        private const val MAX_LIMIT = 1000
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val POS_KEY = Regex("^[0-9a-f]{32}$")
        private const val POS_KEY_COLUMN = "pos_key"
        private const val SUMMARY_COLUMNS =
            "id, eco, eco_volume, family, variation, name, pgn, uci, epd, plies, " +
                "hex(pos_key) AS pos_key, hex(parent_key) AS parent_key"
    }
}
