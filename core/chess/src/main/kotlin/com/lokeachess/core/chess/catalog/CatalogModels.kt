package com.lokeachess.core.chess.catalog

data class OpeningEntry(
    val eco: String,
    val name: String,
    val pgn: String,
    val uciMoves: List<String>,
    val epd: String,
)

interface OpeningCatalog {
    suspend fun allOpenings(): Result<List<OpeningEntry>>

    suspend fun searchOpenings(query: String, limit: Int = 50): Result<List<OpeningEntry>>

    suspend fun findByEco(eco: String, limit: Int = 50): Result<List<OpeningEntry>>

    suspend fun findByEpd(epd: String, limit: Int = 10): Result<List<OpeningEntry>>

    suspend fun findByUciPrefix(movesUci: List<String>, limit: Int = 25): Result<List<OpeningEntry>>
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
