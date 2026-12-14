package com.lokeachess.app.data.openings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class ExplorerDatabase(val apiPath: String, val label: String) {
    MASTERS("masters", "Masters"),
    LICHESS("lichess", "Lichess"),
}

enum class ExplorerSpeed(val apiValue: String, val label: String) {
    ULTRA_BULLET("ultraBullet", "UltraBullet"),
    BULLET("bullet", "Bullet"),
    BLITZ("blitz", "Blitz"),
    RAPID("rapid", "Rapid"),
    CLASSICAL("classical", "Classical"),
    CORRESPONDENCE("correspondence", "Correspondence"),
}

data class ExplorerFilters(
    val speeds: Set<ExplorerSpeed> = DEFAULT_SPEEDS,
    val ratings: Set<Int> = DEFAULT_RATINGS,
) {
    companion object {
        val DEFAULT_SPEEDS = setOf(ExplorerSpeed.BLITZ, ExplorerSpeed.RAPID, ExplorerSpeed.CLASSICAL)
        val DEFAULT_RATINGS = setOf(1600, 1800, 2000, 2200)
        val RATING_GROUPS = listOf(0, 1000, 1200, 1400, 1600, 1800, 2000, 2200, 2500)
    }
}

data class ExplorerMoveStats(
    val uci: String,
    val san: String,
    val white: Int,
    val draws: Int,
    val black: Int,
    val averageRating: Int?,
    val openingName: String?,
    val eco: String?,
) {
    val total: Int get() = white + draws + black
}

data class ExplorerGame(
    val id: String,
    val url: String,
    val winner: String?,
    val speed: String?,
    val mode: String?,
    val whiteName: String,
    val whiteRating: Int?,
    val blackName: String,
    val blackRating: Int?,
    val year: Int?,
    val month: String?,
    val uci: String?,
)

data class ExplorerStats(
    val openingName: String?,
    val eco: String?,
    val white: Int,
    val draws: Int,
    val black: Int,
    val moves: List<ExplorerMoveStats>,
    val topGames: List<ExplorerGame>,
) {
    val total: Int get() = white + draws + black
}

sealed class ExplorerError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class MissingToken : ExplorerError("Add a Lichess token to load online statistics.")
    class Unauthorized : ExplorerError("Lichess rejected the token. Check it and try again.")
    class RateLimited : ExplorerError("Lichess is rate-limiting requests. Try again shortly.")
    class BadRequest(detail: String) : ExplorerError(detail.ifBlank { "Lichess rejected the request." })
    class Http(code: Int, detail: String) : ExplorerError("Lichess request failed (HTTP $code). $detail".trim())
    class Malformed(detail: String, cause: Throwable? = null) : ExplorerError("Invalid explorer response: $detail", cause)
    class Network(detail: String, cause: Throwable? = null) : ExplorerError("Could not reach Lichess: $detail", cause)
}

data class ExplorerHttpResponse(
    val code: Int,
    val body: String,
    val retryAfterSeconds: Long? = null,
)

interface ExplorerHttpClient {
    suspend fun get(url: String, headers: Map<String, String>): ExplorerHttpResponse
}

class HttpUrlConnectionExplorerClient : ExplorerHttpClient {
    override suspend fun get(url: String, headers: Map<String, String>): ExplorerHttpResponse =
        withContext(Dispatchers.IO) {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Lokeachess/0.1 (Android)")
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                ExplorerHttpResponse(
                    code = code,
                    body = body,
                    retryAfterSeconds = connection.getHeaderField("Retry-After")?.toLongOrNull(),
                )
            } catch (t: Throwable) {
                throw ExplorerError.Network(t.message ?: t.javaClass.simpleName, t)
            } finally {
                connection.disconnect()
            }
        }
}

interface ExplorerDataSource {
    suspend fun fetch(
        database: ExplorerDatabase,
        fen: String,
        play: List<String>,
        filters: ExplorerFilters,
        token: String?,
    ): Result<ExplorerStats>
}

class OpeningExplorerApi(
    private val client: ExplorerHttpClient = HttpUrlConnectionExplorerClient(),
    private val baseUrl: String = "https://explorer.lichess.org",
) : ExplorerDataSource {
    override suspend fun fetch(
        database: ExplorerDatabase,
        fen: String,
        play: List<String>,
        filters: ExplorerFilters,
        token: String?,
    ): Result<ExplorerStats> {
        val url = buildUrl(database, fen, play, filters)
        val headers = buildMap {
            put("Accept", "application/json")
            if (!token.isNullOrBlank()) put("Authorization", "Bearer $token")
        }
        var attempt = 0
        while (true) {
            val response = try {
                client.get(url, headers)
            } catch (error: ExplorerError) {
                return Result.failure(error)
            } catch (t: Throwable) {
                return Result.failure(ExplorerError.Network(t.message ?: t.javaClass.simpleName, t))
            }
            when {
                response.code == 200 -> return parse(response.body)
                response.code == 401 || response.code == 403 -> return Result.failure(ExplorerError.Unauthorized())
                response.code == 429 && attempt == 0 -> {
                    attempt++
                    delay(((response.retryAfterSeconds ?: 2L).coerceIn(1L, 10L)) * 1_000L)
                }
                response.code == 429 -> return Result.failure(ExplorerError.RateLimited())
                response.code in 400..499 -> return Result.failure(
                    ExplorerError.BadRequest(response.body.take(300)),
                )
                else -> return Result.failure(
                    ExplorerError.Http(response.code, response.body.take(300)),
                )
            }
        }
    }

    fun buildUrl(
        database: ExplorerDatabase,
        fen: String,
        play: List<String>,
        filters: ExplorerFilters,
    ): String {
        val params = mutableListOf(
            "fen=${encode(fen)}",
            "moves=12",
            "topGames=${if (database == ExplorerDatabase.MASTERS) 8 else 4}",
        )
        if (play.isNotEmpty()) {
            params += "play=${encode(play.joinToString(","))}"
        }
        if (database == ExplorerDatabase.LICHESS) {
            params += "variant=standard"
            if (filters.speeds.isNotEmpty()) {
                params += "speeds=${filters.speeds.joinToString(",") { it.apiValue }}"
            }
            if (filters.ratings.isNotEmpty()) {
                params += "ratings=${filters.ratings.sorted().joinToString(",")}"
            }
        }
        return "$baseUrl/${database.apiPath}?${params.joinToString("&")}"
    }

    fun parse(body: String): Result<ExplorerStats> = runCatching {
        val dto = json.decodeFromString<ExplorerResponseDto>(body)
        validate(dto)
    }.recoverCatching { error ->
        throw ExplorerError.Malformed(error.message ?: "could not parse JSON", error)
    }

    private fun validate(dto: ExplorerResponseDto): ExplorerStats {
        if (dto.white < 0 || dto.draws < 0 || dto.black < 0) {
            throw ExplorerError.Malformed("negative game counts")
        }
        val moves = dto.moves.mapNotNull { move ->
            if (move.uci.length < 4 || move.white < 0 || move.draws < 0 || move.black < 0) {
                null
            } else {
                ExplorerMoveStats(
                    uci = move.uci,
                    san = move.san.ifBlank { move.uci },
                    white = move.white,
                    draws = move.draws,
                    black = move.black,
                    averageRating = move.averageRating,
                    openingName = move.opening?.name,
                    eco = move.opening?.eco,
                )
            }
        }
        val games = dto.topGames.mapNotNull { game ->
            val white = game.white ?: return@mapNotNull null
            val black = game.black ?: return@mapNotNull null
            ExplorerGame(
                id = game.id,
                url = game.url,
                winner = game.winner,
                speed = game.speed,
                mode = game.mode,
                whiteName = white.name,
                whiteRating = white.rating,
                blackName = black.name,
                blackRating = black.rating,
                year = game.year,
                month = game.month,
                uci = game.uci,
            )
        }
        return ExplorerStats(
            openingName = dto.opening?.name?.takeIf { it.isNotBlank() },
            eco = dto.opening?.eco?.takeIf { it.isNotBlank() },
            white = dto.white,
            draws = dto.draws,
            black = dto.black,
            moves = moves,
            topGames = games,
        )
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private companion object {
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = false
        }
    }
}

@Serializable
private data class ExplorerResponseDto(
    val opening: ExplorerOpeningDto? = null,
    val white: Int = 0,
    val draws: Int = 0,
    val black: Int = 0,
    val moves: List<ExplorerMoveDto> = emptyList(),
    val topGames: List<ExplorerGameDto> = emptyList(),
)

@Serializable
private data class ExplorerOpeningDto(
    val eco: String? = null,
    val name: String? = null,
)

@Serializable
private data class ExplorerMoveDto(
    val uci: String = "",
    val san: String = "",
    val averageRating: Int? = null,
    val white: Int = 0,
    val draws: Int = 0,
    val black: Int = 0,
    val opening: ExplorerOpeningDto? = null,
)

@Serializable
private data class ExplorerGameDto(
    val id: String = "",
    val url: String = "",
    val winner: String? = null,
    val speed: String? = null,
    val mode: String? = null,
    val white: ExplorerPlayerDto? = null,
    val black: ExplorerPlayerDto? = null,
    val year: Int? = null,
    val month: String? = null,
    val uci: String? = null,
)

@Serializable
private data class ExplorerPlayerDto(
    val name: String = "",
    val rating: Int? = null,
    @SerialName("title") val title: String? = null,
)
