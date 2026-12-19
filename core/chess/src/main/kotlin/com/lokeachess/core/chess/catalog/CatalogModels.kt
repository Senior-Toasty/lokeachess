package com.lokeachess.core.chess.catalog

data class OpeningEntry(
    val eco: String,
    val name: String,
    val pgn: String,
    val uciMoves: List<String>,
    val epd: String,
)

/**
 * A row of the catalog found through [OpeningCatalog.findByPositionKeys], with the columns
 * recognition needs on top of [OpeningEntry].
 */
data class OpeningPositionMatch(
    /** Lower-case hex of the 16-byte `pos_key` this row was found by. */
    val posKey: String,
    val eco: String,
    val name: String,
    val pgn: String,
    val uciMoves: List<String>,
    val epd: String,
    val plies: Int,
)

/**
 * A catalogue row with every column the explorer shows: the name split into family and
 * variation, the ECO volume, the position key and the key of the position one ply earlier.
 */
data class OpeningSummary(
    val id: Long,
    val eco: String,
    val ecoVolume: String,
    val family: String,
    val variation: String?,
    val name: String,
    val pgn: String,
    val uciMoves: List<String>,
    val epd: String,
    val plies: Int,
    /** Lower-case hex of `pos_key`: the position this line reaches. */
    val posKey: String,
    /** Lower-case hex of `parent_key`: the position one ply before it. */
    val parentKey: String,
) {
    val moveCount: Int get() = uciMoves.size

    /** "Main line" for a family's own row, otherwise the variation after the colon. */
    val variationLabel: String get() = variation?.takeIf { it.isNotBlank() } ?: "Main line"
}

/** One opening family (the part of the name before the colon) with its catalogue counts. */
data class OpeningFamilySummary(
    val family: String,
    /** Lowest ECO code the family uses, e.g. B20 for the Sicilian Defense. */
    val eco: String,
    val ecoVolume: String,
    val openingCount: Int,
    /** Rows that are a named variation rather than the family's main line. */
    val variationCount: Int,
)

/** One ECO volume (A-E) with its catalogue counts. */
data class EcoVolumeSummary(
    val volume: String,
    val openingCount: Int,
    val familyCount: Int,
)

interface OpeningCatalog {
    suspend fun allOpenings(): Result<List<OpeningEntry>>

    suspend fun searchOpenings(query: String, limit: Int = 50): Result<List<OpeningEntry>>

    suspend fun findByEco(eco: String, limit: Int = 50): Result<List<OpeningEntry>>

    suspend fun findByEpd(epd: String, limit: Int = 10): Result<List<OpeningEntry>>

    suspend fun findByUciPrefix(movesUci: List<String>, limit: Int = 25): Result<List<OpeningEntry>>

    /**
     * Rows whose `pos_key` is one of [posKeys], a lower-case hex list. One indexed query answers
     * a whole game's positions; keys that are not in the catalog are simply absent from the
     * result.
     */
    suspend fun findByPositionKeys(
        posKeys: List<String>,
        limit: Int = 200,
    ): Result<List<OpeningPositionMatch>>

    /**
     * Explorer search over names, variations, families and ECO codes. [query] may be a name
     * fragment in any case and with or without diacritics or punctuation, or an ECO code or
     * volume ("B", "B9", "B90"). A single letter A-E is read as the whole volume. An empty query
     * returns no rows: the browse lists have their own queries.
     */
    suspend fun searchCatalogue(
        query: String,
        limit: Int = 40,
        offset: Int = 0,
    ): Result<List<OpeningSummary>>

    /** The five ECO volumes with their opening and family counts. */
    suspend fun ecoVolumes(): Result<List<EcoVolumeSummary>>

    /** Families ordered by name, optionally only one volume's. */
    suspend fun families(
        volume: String? = null,
        limit: Int = 60,
        offset: Int = 0,
    ): Result<List<OpeningFamilySummary>>

    /** Every row of one family, main line first. */
    suspend fun familyOpenings(
        family: String,
        limit: Int = 50,
        offset: Int = 0,
    ): Result<List<OpeningSummary>>

    suspend fun openingById(id: Long): Result<OpeningSummary?>

    /** The row stored for exactly [movesUci], if the book has that line. */
    suspend fun openingByMoves(movesUci: List<String>): Result<OpeningSummary?>

    /**
     * Rows that reach exactly the position keyed by [posKey] (lower-case hex), deepest line
     * first. A transposition has more than one row here.
     */
    suspend fun openingsAtPosition(
        posKey: String,
        limit: Int = 10,
    ): Result<List<OpeningSummary>>

    /**
     * Rows whose last move leads to [posKey], i.e. the continuations of that position. This is
     * `parent_key`, so a transposed position lists its continuations whatever the move order.
     */
    suspend fun openingsAfterPosition(
        posKey: String,
        limit: Int = 60,
    ): Result<List<OpeningSummary>>
}

data class PuzzleEntry(
    val puzzleId: String,
    val fen: String,
    val movesUci: List<String>,
    val rating: Int?,
    val popularity: Int?,
    val themes: List<String>,
    val openingTags: List<String>,
)

interface PuzzleCatalog {
    suspend fun isAvailable(): Boolean

    suspend fun getPuzzleById(puzzleId: String): Result<PuzzleEntry?>

    suspend fun findPuzzles(
        minRating: Int? = null,
        maxRating: Int? = null,
        theme: String? = null,
        limit: Int = 25,
        offset: Int = 0,
    ): Result<List<PuzzleEntry>>

    suspend fun getRandomPuzzle(
        minRating: Int? = null,
        maxRating: Int? = null,
        theme: String? = null,
    ): Result<PuzzleEntry?>

    suspend fun listThemes(): Result<List<String>>
}
