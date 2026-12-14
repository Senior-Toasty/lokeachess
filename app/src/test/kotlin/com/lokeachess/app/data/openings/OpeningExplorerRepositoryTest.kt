package com.lokeachess.app.data.openings

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningExplorerRepositoryTest {

    private val query = ExplorerQuery(
        database = ExplorerDatabase.MASTERS,
        fen = "fen",
        play = emptyList(),
        filters = ExplorerFilters(),
    )

    private val stats = ExplorerStats(
        openingName = "Test",
        eco = "A00",
        white = 1,
        draws = 1,
        black = 1,
        moves = emptyList(),
        topGames = emptyList(),
    )

    @Test
    fun missingTokenReturnsFailureWithoutCallingApi() = runTest {
        val dataSource = FakeDataSource(Result.success(stats))
        val repository = OpeningExplorerRepository(dataSource, tokenProvider = { null })
        val result = repository.fetch(query)
        assertTrue(result.exceptionOrNull() is ExplorerError.MissingToken)
        assertEquals(0, dataSource.calls)
    }

    @Test
    fun successfulResponseIsCached() = runTest {
        val dataSource = FakeDataSource(Result.success(stats))
        val repository = OpeningExplorerRepository(dataSource, tokenProvider = { "token" })
        repository.fetch(query).getOrThrow()
        repository.fetch(query).getOrThrow()
        assertEquals(1, dataSource.calls)
    }

    @Test
    fun failuresAreNotCached() = runTest {
        val dataSource = FakeDataSource(Result.failure(ExplorerError.RateLimited()))
        val repository = OpeningExplorerRepository(dataSource, tokenProvider = { "token" })
        assertTrue(repository.fetch(query).isFailure)
        dataSource.result = Result.success(stats)
        assertTrue(repository.fetch(query).isSuccess)
        assertEquals(2, dataSource.calls)
    }

    @Test
    fun concurrentRequestsShareOneCall() = runTest {
        val dataSource = FakeDataSource(Result.success(stats))
        val repository = OpeningExplorerRepository(dataSource, tokenProvider = { "token" })
        val first = async { repository.fetch(query) }
        val second = async { repository.fetch(query) }
        first.await().getOrThrow()
        second.await().getOrThrow()
        assertEquals(1, dataSource.calls)
    }

    @Test
    fun expiredCacheRefetches() = runTest {
        var now = 0L
        val dataSource = FakeDataSource(Result.success(stats))
        val repository = OpeningExplorerRepository(
            dataSource,
            tokenProvider = { "token" },
            cacheTtlMs = 1_000L,
            nowMs = { now },
        )
        repository.fetch(query).getOrThrow()
        now = 1_001L
        repository.fetch(query).getOrThrow()
        assertEquals(2, dataSource.calls)
    }

    private class FakeDataSource(
        var result: Result<ExplorerStats>,
    ) : ExplorerDataSource {
        var calls = 0
        override suspend fun fetch(
            database: ExplorerDatabase,
            fen: String,
            play: List<String>,
            filters: ExplorerFilters,
            token: String?,
        ): Result<ExplorerStats> {
            calls++
            return result
        }
    }
}
