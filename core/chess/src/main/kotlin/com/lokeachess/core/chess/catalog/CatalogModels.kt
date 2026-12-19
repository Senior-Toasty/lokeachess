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
