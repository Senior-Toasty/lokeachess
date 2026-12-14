package com.lokeachess.app.data.openings

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningExplorerApiTest {

    private val sample = """
        {
          "opening": {"eco": "B00", "name": "King's Pawn Game"},
          "white": 10,
          "draws": 20,
          "black": 30,
          "moves": [
            {"uci":"e2e4","san":"e4","averageRating":2400,"white":4,"draws":8,"black":12,
             "opening":{"eco":"B00","name":"King's Pawn Game"}}
          ],
          "topGames": [
            {"uci":"e2e4","id":"abc","url":"/game/abc","winner":"white","speed":"blitz","mode":"rated",
             "white":{"name":"White","rating":2800},"black":{"name":"Black","rating":2790},
             "year":2025,"month":"2025-10"}
          ]
        }
    """.trimIndent()

    @Test
    fun parsesValidResponse() {
        val result = OpeningExplorerApi().parse(sample)
        assertTrue(result.isSuccess)
        val stats = result.getOrThrow()
        assertEquals("King's Pawn Game", stats.openingName)
        assertEquals(60, stats.total)
        assertEquals(1, stats.moves.size)
        assertEquals(24, stats.moves.first().total)
        assertEquals("White", stats.topGames.first().whiteName)
    }

    @Test
    fun parsesEmptyResponse() {
        val result = OpeningExplorerApi().parse(
            """{"white":0,"draws":0,"black":0,"moves":[],"topGames":[]}""",
        )
        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrThrow().total)
        assertTrue(result.getOrThrow().moves.isEmpty())
    }

    @Test
    fun rejectsMalformedJson() {
        val result = OpeningExplorerApi().parse("not-json")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ExplorerError.Malformed)
    }

    @Test
    fun rejectsNegativeCounts() {
        val result = OpeningExplorerApi().parse("""{"white":-1,"draws":0,"black":0}""")
        assertTrue(result.isFailure)
    }

    @Test
    fun buildsMastersUrl() {
        val url = OpeningExplorerApi().buildUrl(
            database = ExplorerDatabase.MASTERS,
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            play = listOf("e2e4"),
            filters = ExplorerFilters(),
        )
        assertTrue(url.startsWith("https://explorer.lichess.org/masters?"))
        assertTrue(url.contains("play=e2e4"))
        assertTrue(url.contains("fen=rnbqkbnr%2Fpppppppp"))
    }

    @Test
    fun buildsLichessUrlWithSupportedFilters() {
        val url = OpeningExplorerApi().buildUrl(
            database = ExplorerDatabase.LICHESS,
            fen = "start",
            play = emptyList(),
            filters = ExplorerFilters(
                speeds = setOf(ExplorerSpeed.BLITZ, ExplorerSpeed.RAPID),
                ratings = setOf(1600, 2000),
            ),
        )
        assertTrue(url.contains("variant=standard"))
        assertTrue(url.contains("speeds=blitz,rapid") || url.contains("speeds=rapid,blitz"))
        assertTrue(url.contains("ratings=1600,2000"))
    }

    @Test
    fun retriesOnceAfterRateLimit() = runTest {
        val client = FakeClient(
            listOf(
                ExplorerHttpResponse(429, "slow down", retryAfterSeconds = 1),
                ExplorerHttpResponse(200, sample),
            ),
        )
        val result = OpeningExplorerApi(client).fetch(
            ExplorerDatabase.MASTERS,
            "fen",
            emptyList(),
            ExplorerFilters(),
            "token",
        )
        assertTrue(result.isSuccess)
        assertEquals(2, client.calls)
    }

    @Test
    fun mapsUnauthorizedAndServerErrors() = runTest {
        val unauthorized = OpeningExplorerApi(FakeClient(listOf(ExplorerHttpResponse(401, "")))).fetch(
            ExplorerDatabase.MASTERS,
            "fen",
            emptyList(),
            ExplorerFilters(),
            "token",
        )
        assertTrue(unauthorized.exceptionOrNull() is ExplorerError.Unauthorized)

        val server = OpeningExplorerApi(FakeClient(listOf(ExplorerHttpResponse(500, "boom")))).fetch(
            ExplorerDatabase.MASTERS,
            "fen",
            emptyList(),
            ExplorerFilters(),
            "token",
        )
        assertTrue(server.exceptionOrNull() is ExplorerError.Http)
    }

    private class FakeClient(
        responses: List<ExplorerHttpResponse>,
    ) : ExplorerHttpClient {
        private val remaining = responses.toMutableList()
        var calls = 0
        override suspend fun get(url: String, headers: Map<String, String>): ExplorerHttpResponse {
            calls++
            return remaining.removeAt(0)
        }
    }
}
