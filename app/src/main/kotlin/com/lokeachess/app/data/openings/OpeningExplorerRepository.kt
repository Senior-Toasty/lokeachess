package com.lokeachess.app.data.openings

import com.lokeachess.app.data.LichessTokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ExplorerQuery(
    val database: ExplorerDatabase,
    val fen: String,
    val play: List<String>,
    val filters: ExplorerFilters,
)

/**
 * Deduplicates in-flight explorer requests and caches successful responses.
 * Failed responses are never cached, so a retry can recover immediately.
 */
class OpeningExplorerRepository(
    private val api: ExplorerDataSource,
    private val tokenProvider: () -> String?,
    private val cacheTtlMs: Long = 10 * 60 * 1000L,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class CacheEntry(val stats: ExplorerStats, val fetchedAt: Long)

    private val cache = mutableMapOf<ExplorerQuery, CacheEntry>()
    private val inFlight = mutableMapOf<ExplorerQuery, kotlinx.coroutines.Deferred<Result<ExplorerStats>>>()
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun fetch(query: ExplorerQuery): Result<ExplorerStats> {
        cache[query]?.takeIf { nowMs() - it.fetchedAt <= cacheTtlMs }?.let {
            return Result.success(it.stats)
        }
        val token = tokenProvider()
        if (token.isNullOrBlank()) {
            return Result.failure(ExplorerError.MissingToken())
        }
        val deferred = mutex.withLock {
            inFlight[query] ?: scope.async {
                val result = api.fetch(
                    database = query.database,
                    fen = query.fen,
                    play = query.play,
                    filters = query.filters,
                    token = token,
                )
                if (result.isSuccess) {
                    mutex.withLock {
                        cache[query] = CacheEntry(result.getOrThrow(), nowMs())
                    }
                }
                result
            }.also { created ->
                inFlight[query] = created
            }
        }
        return try {
            deferred.await()
        } finally {
            mutex.withLock {
                if (inFlight[query] === deferred) inFlight.remove(query)
            }
        }
    }

    suspend fun clearCache() {
        mutex.withLock { cache.clear() }
    }
}

class ExplorerPreferencesRepository(context: android.content.Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<ExplorerPreferences> = _state.asStateFlow()

    fun setDatabase(database: ExplorerDatabase) = update { it.copy(database = database) }

    fun toggleSpeed(speed: ExplorerSpeed) = update {
        val next = if (speed in it.speeds) it.speeds - speed else it.speeds + speed
        it.copy(speeds = next.ifEmpty { setOf(speed) })
    }

    fun toggleRating(rating: Int) = update {
        val next = if (rating in it.ratings) it.ratings - rating else it.ratings + rating
        it.copy(ratings = next.ifEmpty { setOf(rating) })
    }

    fun reset() = update { ExplorerPreferences() }

    private fun update(transform: (ExplorerPreferences) -> ExplorerPreferences) {
        val next = transform(_state.value)
        prefs.edit()
            .putString(KEY_DATABASE, next.database.name)
            .putString(KEY_SPEEDS, next.speeds.joinToString(",") { it.name })
            .putString(KEY_RATINGS, next.ratings.joinToString(","))
            .apply()
        _state.value = next
    }

    private fun read(): ExplorerPreferences {
        val database = prefs.getString(KEY_DATABASE, null)
            ?.let { runCatching { ExplorerDatabase.valueOf(it) }.getOrNull() }
            ?: ExplorerDatabase.MASTERS
        val speeds = prefs.getString(KEY_SPEEDS, null)
            ?.split(",")
            ?.mapNotNull { runCatching { ExplorerSpeed.valueOf(it) }.getOrNull() }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: ExplorerFilters.DEFAULT_SPEEDS
        val ratings = prefs.getString(KEY_RATINGS, null)
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            ?.filter { it in ExplorerFilters.RATING_GROUPS }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: ExplorerFilters.DEFAULT_RATINGS
        return ExplorerPreferences(database = database, speeds = speeds, ratings = ratings)
    }

    private companion object {
        const val PREFS_NAME = "lokeachess_explorer"
        const val KEY_DATABASE = "database"
        const val KEY_SPEEDS = "speeds"
        const val KEY_RATINGS = "ratings"
    }
}

data class ExplorerPreferences(
    val database: ExplorerDatabase = ExplorerDatabase.MASTERS,
    val speeds: Set<ExplorerSpeed> = ExplorerFilters.DEFAULT_SPEEDS,
    val ratings: Set<Int> = ExplorerFilters.DEFAULT_RATINGS,
) {
    val filters: ExplorerFilters get() = ExplorerFilters(speeds = speeds, ratings = ratings)
}
