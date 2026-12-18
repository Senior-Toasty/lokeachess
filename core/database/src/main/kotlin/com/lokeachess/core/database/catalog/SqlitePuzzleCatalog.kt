package com.lokeachess.core.database.catalog

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.lokeachess.core.chess.catalog.PuzzleCatalog
import com.lokeachess.core.chess.catalog.PuzzleEntry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.Closeable
import java.io.File
import kotlin.random.Random

/**
 * Read-only accessor for `assets/data/puzzles.db`, shipped as `puzzles.db.xz` and executed on
 * [Dispatchers.IO].
 * Inspects the existing SQLite schema via `sqlite_master` and `PRAGMA table_info`
 * without altering tables or requiring migrations, and fails cleanly when absent.
 */
class SqlitePuzzleCatalog private constructor(
    private val opener: ReadOnlyAssetDatabaseOpener,
) : PuzzleCatalog, Closeable {

    private data class PuzzleSchema(
        val tableName: String,
        val idColumn: String,
        val fenColumn: String,
        val movesColumn: String,
        val ratingColumn: String?,
        val popularityColumn: String?,
        val themesColumn: String?,
        val openingTagsColumn: String?,
        val themesJoinTable: String? = null,
        val themeNamesTable: String? = null,
    ) {
        val quotedTable: String get() = ReadOnlyAssetDatabaseOpener.quoteIdentifier(tableName)
        val quotedId: String get() = ReadOnlyAssetDatabaseOpener.quoteIdentifier(idColumn)
        val quotedFen: String get() = ReadOnlyAssetDatabaseOpener.quoteIdentifier(fenColumn)
        val quotedMoves: String get() = ReadOnlyAssetDatabaseOpener.quoteIdentifier(movesColumn)
        val quotedRating: String? get() = ratingColumn?.let(ReadOnlyAssetDatabaseOpener::quoteIdentifier)
        val quotedPopularity: String? get() = popularityColumn?.let(ReadOnlyAssetDatabaseOpener::quoteIdentifier)
        val quotedThemes: String? get() = themesColumn?.let(ReadOnlyAssetDatabaseOpener::quoteIdentifier)
        val quotedOpeningTags: String? get() = openingTagsColumn?.let(ReadOnlyAssetDatabaseOpener::quoteIdentifier)
        val quotedThemesJoin: String? get() = themesJoinTable?.let(ReadOnlyAssetDatabaseOpener::quoteIdentifier)
        val quotedThemeNames: String? get() = themeNamesTable?.let(ReadOnlyAssetDatabaseOpener::quoteIdentifier)
    }

    @Volatile
    private var resolvedSchema: PuzzleSchema? = null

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

    override suspend fun isAvailable(): Boolean = opener.isDatabaseAvailable()

    override suspend fun getPuzzleById(puzzleId: String): Result<PuzzleEntry?> {
        val trimmedId = puzzleId.trim()
        if (trimmedId.isEmpty()) {
            return Result.success(null)
        }
        return opener.withReadableDatabase { db ->
            val schema = inspectSchema(db)
            val sql = "SELECT ${selectColumns(schema)} FROM ${schema.quotedTable} p " +
                "WHERE p.${schema.quotedId} = ? LIMIT 1"
            db.rawQuery(sql, arrayOf(trimmedId)).use { cursor ->
                readEntries(cursor, schema).firstOrNull()
            }
        }
    }

    override suspend fun findPuzzles(
        minRating: Int?,
        maxRating: Int?,
        theme: String?,
        limit: Int,
        offset: Int,
    ): Result<List<PuzzleEntry>> {
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)
        return opener.withReadableDatabase { db ->
            val schema = inspectSchema(db)
            val args = mutableListOf<String>()
            val whereSql = buildWhereClause(
                schema = schema,
                minRating = minRating,
                maxRating = maxRating,
                theme = theme,
                args = args,
            )
            val orderCol = schema.quotedRating ?: schema.quotedId
            args += safeLimit.toString()
            args += safeOffset.toString()

            val sql = "SELECT ${selectColumns(schema)} FROM ${schema.quotedTable} p$whereSql " +
                "ORDER BY $orderCol ASC, p.${schema.quotedId} ASC LIMIT ? OFFSET ?"
            db.rawQuery(sql, args.toTypedArray()).use { cursor ->
                readEntries(cursor, schema)
            }
        }
    }

    override suspend fun getRandomPuzzle(
        minRating: Int?,
        maxRating: Int?,
        theme: String?,
    ): Result<PuzzleEntry?> = opener.withReadableDatabase { db ->
        val schema = inspectSchema(db)
        val args = mutableListOf<String>()
        val whereSql = buildWhereClause(
            schema = schema,
            minRating = minRating,
            maxRating = maxRating,
            theme = theme,
            args = args,
        )
        // `ORDER BY RANDOM()` sorts every matching row (50k rows on an unfiltered request).
        // Counting and then reading one row at a random offset keeps the same uniform pick
        // while letting the rating/theme indexes drive both statements.
        val countSql = "SELECT COUNT(*) FROM ${schema.quotedTable} p$whereSql"
        val total = db.rawQuery(countSql, args.toTypedArray()).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }
        if (total <= 0L) return@withReadableDatabase null
        val offset = Random.nextLong(total)
        val sql = "SELECT ${selectColumns(schema)} FROM ${schema.quotedTable} p$whereSql LIMIT 1 OFFSET ?"
        db.rawQuery(sql, (args + offset.toString()).toTypedArray()).use { cursor ->
            readEntries(cursor, schema).firstOrNull()
        }
    }

    override suspend fun listThemes(): Result<List<String>> = opener.withReadableDatabase { db ->
        val schema = inspectSchema(db)
        val joinTable = schema.quotedThemesJoin
        val namesTable = schema.quotedThemeNames
        if (joinTable != null && namesTable != null) {
            val themeSet = sortedSetOf<String>()
            db.rawQuery(
                "SELECT DISTINCT t.name FROM $namesTable t " +
                    "JOIN $joinTable pt ON pt.theme_id = t.id ORDER BY t.name LIMIT 5000",
                emptyArray(),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = if (!cursor.isNull(0)) cursor.getString(0) else ""
                    if (name.isNotBlank()) themeSet += name
                }
            }
            return@withReadableDatabase themeSet.toList()
        }
        val themesCol = schema.quotedThemes ?: return@withReadableDatabase emptyList()
        val themeSet = sortedSetOf<String>()
        db.rawQuery(
            "SELECT DISTINCT $themesCol FROM ${schema.quotedTable} " +
                "WHERE $themesCol IS NOT NULL AND $themesCol != '' LIMIT 5000",
            emptyArray(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val raw = if (!cursor.isNull(0)) cursor.getString(0) else ""
                for (token in splitTags(raw)) {
                    themeSet += token
                }
            }
        }
        themeSet.toList()
    }

    override fun close() {
        resolvedSchema = null
        opener.close()
    }

    private fun inspectSchema(db: SQLiteDatabase): PuzzleSchema {
        resolvedSchema?.let { return it }

        val tables = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
            emptyArray(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0)
                if (!name.isNullOrBlank()) {
                    tables += name
                }
            }
        }

        val targetTable = tables.firstOrNull { it.equals("puzzles", ignoreCase = true) }
            ?: tables.firstOrNull { it.equals("puzzle", ignoreCase = true) }
            ?: tables.firstOrNull()
            ?: throw IllegalStateException("No puzzle table found in puzzles database")

        val columnsByLower = linkedMapOf<String, String>()
        val quotedTable = ReadOnlyAssetDatabaseOpener.quoteIdentifier(targetTable)
        db.rawQuery("PRAGMA table_info($quotedTable)", emptyArray()).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                val colName = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                if (!colName.isNullOrBlank()) {
                    columnsByLower[colName.lowercase()] = colName
                }
            }
        }

        fun pick(vararg candidates: String): String? =
            candidates.firstNotNullOfOrNull { columnsByLower[it] }

        val idCol = pick("puzzle_id", "puzzleid", "id")
            ?: throw IllegalStateException("Puzzle table '$targetTable' is missing an id column")
        val fenCol = pick("fen", "epd")
            ?: throw IllegalStateException("Puzzle table '$targetTable' is missing a fen column")
        val movesCol = pick("moves", "uci", "moves_uci", "solution")
            ?: throw IllegalStateException("Puzzle table '$targetTable' is missing a moves column")

        val themesJoin = tables.firstOrNull { it.equals("puzzle_themes", ignoreCase = true) }
        val themeNames = tables.firstOrNull { it.equals("themes", ignoreCase = true) }
        val schema = PuzzleSchema(
            tableName = targetTable,
            idColumn = idCol,
            fenColumn = fenCol,
            movesColumn = movesCol,
            ratingColumn = pick("rating", "elo"),
            popularityColumn = pick("popularity"),
            themesColumn = pick("themes", "theme"),
            openingTagsColumn = pick("opening_tags", "openingtags", "opening", "eco"),
            themesJoinTable = themesJoin,
            themeNamesTable = themeNames,
        )
        resolvedSchema = schema
        return schema
    }

    private fun selectColumns(schema: PuzzleSchema): String = buildString {
        append(schema.quotedId).append(" AS puzzle_id, ")
        append(schema.quotedFen).append(" AS fen, ")
        append(schema.quotedMoves).append(" AS moves, ")
        append(schema.quotedRating ?: "NULL").append(" AS rating, ")
        append(schema.quotedPopularity ?: "NULL").append(" AS popularity, ")
        append(themesSelectSql(schema)).append(" AS themes, ")
        append(schema.quotedOpeningTags ?: "NULL").append(" AS opening_tags")
    }

    private fun themesSelectSql(schema: PuzzleSchema): String {
        val joinTable = schema.quotedThemesJoin
        val namesTable = schema.quotedThemeNames
        return if (joinTable != null && namesTable != null) {
            "(SELECT GROUP_CONCAT(t.name, ',') FROM $joinTable pt " +
                "JOIN $namesTable t ON t.id = pt.theme_id " +
                "WHERE pt.puzzle_id = p.${schema.quotedId})"
        } else {
            schema.quotedThemes ?: "NULL"
        }
    }

    private fun buildWhereClause(
        schema: PuzzleSchema,
        minRating: Int?,
        maxRating: Int?,
        theme: String?,
        args: MutableList<String>,
    ): String {
        val clauses = mutableListOf<String>()
        val ratingCol = schema.quotedRating
        if (ratingCol != null) {
            if (minRating != null) {
                clauses += "$ratingCol >= ?"
                args += minRating.toString()
            }
            if (maxRating != null) {
                clauses += "$ratingCol <= ?"
                args += maxRating.toString()
            }
        }
        val normalizedTheme = theme?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val themesCol = schema.quotedThemes
        val joinTable = schema.quotedThemesJoin
        val namesTable = schema.quotedThemeNames
        if (normalizedTheme != null) {
            when {
                themesCol != null -> {
                    val escaped = ReadOnlyAssetDatabaseOpener.escapeLikePattern(normalizedTheme)
                    clauses += "((' ' || LOWER($themesCol) || ' ') LIKE ? ESCAPE '\\' " +
                        "OR (',' || LOWER($themesCol) || ',') LIKE ? ESCAPE '\\')"
                    args += "% $escaped %"
                    args += "%,$escaped,%"
                }
                joinTable != null && namesTable != null -> {
                    clauses += "EXISTS (SELECT 1 FROM $joinTable pt JOIN $namesTable t " +
                        "ON t.id = pt.theme_id WHERE pt.puzzle_id = p.${schema.quotedId} " +
                        "AND LOWER(t.name) = ?)"
                    args += normalizedTheme
                }
                else -> clauses += "1 = 0"
            }
        }
        return if (clauses.isEmpty()) "" else " WHERE " + clauses.joinToString(" AND ")
    }

    private fun readEntries(cursor: Cursor, schema: PuzzleSchema): List<PuzzleEntry> {
        val entries = ArrayList<PuzzleEntry>(cursor.count.coerceAtLeast(0))
        val idIdx = cursor.getColumnIndex("puzzle_id")
        val fenIdx = cursor.getColumnIndex("fen")
        val movesIdx = cursor.getColumnIndex("moves")
        val ratingIdx = cursor.getColumnIndex("rating")
        val popIdx = cursor.getColumnIndex("popularity")
        val themesIdx = cursor.getColumnIndex("themes")
        val openingIdx = cursor.getColumnIndex("opening_tags")

        while (cursor.moveToNext()) {
            val id = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getString(idIdx) else ""
            val fen = if (fenIdx >= 0 && !cursor.isNull(fenIdx)) cursor.getString(fenIdx) else ""
            val rawMoves = if (movesIdx >= 0 && !cursor.isNull(movesIdx)) cursor.getString(movesIdx) else ""
            val moves = rawMoves.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
            if (id.isBlank() || fen.isBlank() || moves.isEmpty()) {
                continue
            }
            val rating = if (schema.ratingColumn != null && ratingIdx >= 0 && !cursor.isNull(ratingIdx)) {
                cursor.getInt(ratingIdx)
            } else {
                null
            }
            val popularity = if (schema.popularityColumn != null && popIdx >= 0 && !cursor.isNull(popIdx)) {
                cursor.getInt(popIdx)
            } else {
                null
            }
            val rawThemes = if (themesIdx >= 0 && !cursor.isNull(themesIdx)) cursor.getString(themesIdx) else ""
            val rawOpening = if (openingIdx >= 0 && !cursor.isNull(openingIdx)) cursor.getString(openingIdx) else ""

            entries += PuzzleEntry(
                puzzleId = id.trim(),
                fen = fen.trim(),
                movesUci = moves,
                rating = rating,
                popularity = popularity,
                themes = splitTags(rawThemes),
                openingTags = splitTags(rawOpening),
            )
        }
        return entries
    }

    private fun splitTags(raw: String): List<String> =
        raw.split(TAG_SEPARATOR_REGEX).map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val DEFAULT_ASSET_PATH = "data/puzzles.db"
        private const val MAX_LIMIT = 100
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val TAG_SEPARATOR_REGEX = Regex("[\\s,]+")
    }
}
