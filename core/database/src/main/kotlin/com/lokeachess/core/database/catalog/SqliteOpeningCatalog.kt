package com.lokeachess.core.database.catalog

import android.content.Context
import android.database.Cursor
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningEntry
import com.lokeachess.core.chess.catalog.OpeningPositionMatch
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

    override fun close() {
        opener.close()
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
    }
}
