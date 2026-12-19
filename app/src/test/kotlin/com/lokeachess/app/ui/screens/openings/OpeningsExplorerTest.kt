package com.lokeachess.app.ui.screens.openings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.CatalogOpeningRecognizer
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The explorer against the shipped catalogue: browse, search, detail and position exploration
 * are driven through the view model, so what is asserted is what the screens render.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpeningsExplorerTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var catalog: SqliteOpeningCatalog

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        context = ApplicationProvider.getApplicationContext()
        catalog = SqliteOpeningCatalog(context, ioDispatcher = dispatcher)
    }

    @After
    fun tearDown() {
        catalog.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(catalogue: OpeningCatalog = catalog): OpeningsViewModel =
        OpeningsViewModel(
            catalog = catalogue,
            chessCore = FixtureChessGateway(),
            openingRecognizer = CatalogOpeningRecognizer(catalogue),
        )

    // ------------------------------------------------------------------ browse

    @Test
    fun theCatalogueOpensOnVolumesAndFamilies() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.state.value

        assertFalse(state.isLoading)
        assertNull(state.loadError)
        assertEquals(listOf("A", "B", "C", "D", "E"), state.volumes.map { it.volume })
        assertEquals(3865, state.volumes.sumOf { it.openingCount })
        assertEquals("Alekhine Defense", state.families.first().family)
        assertFalse(state.familiesExhausted)
    }

    @Test
    fun aVolumeFiltersTheFamiliesToItsOwn() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.selectVolume("B")
        advanceUntilIdle()

        val families = vm.state.value.families
        assertTrue(families.isNotEmpty())
        assertTrue(families.all { it.ecoVolume == "B" })
        assertTrue(families.any { it.family == "Sicilian Defense" })
        assertFalse(families.any { it.family == "Réti Opening" })

        // The unfiltered list pages alphabetically from the start again.
        vm.selectVolume(null)
        advanceUntilIdle()
        assertEquals("Alekhine Defense", vm.state.value.families.first().family)
    }

    @Test
    fun openingAFamilyListsItsOpeningsFromTheMainLine() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.selectVolume("B")
        advanceUntilIdle()
        val sicilian = vm.state.value.families.first { it.family == "Sicilian Defense" }

        vm.openFamily(sicilian)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals("Sicilian Defense", state.openFamily?.family)
        assertEquals("Sicilian Defense", state.familyOpenings.first().name)
        assertEquals(2, state.familyOpenings.first().moveCount)
        assertTrue(state.familyOpenings.size > 20)
        assertFalse(state.familyOpeningsExhausted)
        assertTrue(state.canNavigateBack)

        // The family list is paged: the next page continues where this one stopped.
        val firstPage = state.familyOpenings.size
        vm.loadMoreFamilyOpenings()
        advanceUntilIdle()
        assertTrue(vm.state.value.familyOpenings.size > firstPage)
    }

    // ------------------------------------------------------------------ search

    @Test
    fun searchReturnsRealCatalogueRecords() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onQueryChange("najdorf")
        advanceTimeBy(300)
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(state.searchRan)
        assertNull(state.searchError)
        assertEquals("Sicilian Defense: Najdorf Variation", state.searchResults.first().name)
        assertEquals("B90", state.searchResults.first().eco)
        assertEquals(10, state.searchResults.first().moveCount)
    }

    @Test
    fun typingIsDebouncedIntoOneQuery() = runTest(dispatcher) {
        val counting = CountingCatalog(catalog)
        val vm = viewModel(counting)
        advanceUntilIdle()
        val before = counting.searches

        vm.onQueryChange("s")
        vm.onQueryChange("si")
        vm.onQueryChange("sic")
        advanceTimeBy(100)
        assertEquals(before, counting.searches)

        advanceTimeBy(200)
        advanceUntilIdle()
        assertEquals(before + 1, counting.searches)
        assertEquals("sic", vm.state.value.query)
        assertTrue(vm.state.value.searchResults.isNotEmpty())
    }

    @Test
    fun aSearchWithNoMatchesIsAnEmptyResultNotAnError() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onQueryChange("zzzz")
        advanceTimeBy(300)
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(state.searchRan)
        assertTrue(state.searchResults.isEmpty())
        assertNull(state.searchError)
    }

    @Test
    fun clearingTheQueryClearsTheResults() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onQueryChange("sicilian")
        advanceTimeBy(300)
        advanceUntilIdle()
        assertTrue(vm.state.value.searchResults.isNotEmpty())

        vm.onQueryChange("")
        advanceUntilIdle()

        assertFalse(vm.state.value.searchRan)
        assertTrue(vm.state.value.searchResults.isEmpty())
    }

    @Test
    fun searchPagesThroughTheMatches() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onQueryChange("sicilian")
        advanceTimeBy(300)
        advanceUntilIdle()
        val firstPage = vm.state.value.searchResults.size
        assertEquals(40, firstPage)
        assertFalse(vm.state.value.searchExhausted)

        vm.loadMoreSearch()
        advanceUntilIdle()

        assertEquals(80, vm.state.value.searchResults.size)
        assertEquals(80, vm.state.value.searchResults.distinctBy { it.id }.size)
    }

    @Test
    fun aFailingCatalogueShowsAnErrorAndRetryRecovers() = runTest(dispatcher) {
        val flaky = FlakyCatalog(catalog)
        val vm = viewModel(flaky)
        advanceUntilIdle()

        assertNotNull(vm.state.value.loadError)
        assertTrue(vm.state.value.families.isEmpty())

        vm.retry()
        advanceUntilIdle()

        assertNull(vm.state.value.loadError)
        assertTrue(vm.state.value.families.isNotEmpty())
    }

    // ------------------------------------------------------------------ detail

    @Test
    fun theDetailShowsTheLineItsParentAndItsVariations() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val adams = catalog.openingByMoves(
            "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 h2h3".split(" "),
        ).getOrThrow()!!

        vm.openOpening(adams)
        advanceUntilIdle()

        val detail = vm.state.value.detail!!
        assertFalse(detail.loading)
        assertTrue(detail.validated)
        assertNull(detail.error)
        assertNotNull(detail.position)
        assertEquals("Sicilian Defense: Najdorf Variation, Adams Attack", detail.summary.name)
        assertEquals("Sicilian Defense: Najdorf Variation", detail.parent?.name)
        assertEquals(11, detail.summary.moveCount)
        assertTrue(detail.sanLine.endsWith("h3"))

        // The Najdorf itself is the branch point: its stored variations continue from it.
        val najdorf = catalog.openingByMoves(adams.uciMoves.dropLast(1)).getOrThrow()!!
        vm.openOpening(najdorf)
        advanceUntilIdle()

        val branch = vm.state.value.detail!!
        assertTrue(branch.validated)
        assertTrue(branch.variations.isNotEmpty())
        assertTrue(branch.variations.none { it.id == najdorf.id })
        assertEquals("Sicilian Defense: Najdorf Variation", branch.summary.name)
    }

    @Test
    fun aRowThatDoesNotReplayToItsPositionIsNotShownAsValid() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        // A real row whose line the fixture gateway does not know.
        val reti = catalog.openingByMoves(listOf("g1f3", "d7d5", "c2c4")).getOrThrow()!!

        vm.openOpening(reti)
        advanceUntilIdle()

        val detail = vm.state.value.detail!!
        assertFalse(detail.validated)
        assertNotNull(detail.error)
        assertNull(detail.position)
    }

    @Test
    fun theDetailAndTheFamilyViewUnwindBeforeTheScreen() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.selectVolume("B")
        advanceUntilIdle()
        val family = vm.state.value.families.first { it.family == "Sicilian Defense" }

        vm.openFamily(family)
        advanceUntilIdle()
        assertTrue(vm.state.value.canNavigateBack)
        assertTrue(vm.navigateBack())
        assertNull(vm.state.value.openFamily)
        assertFalse(vm.state.value.canNavigateBack)
        assertFalse(vm.navigateBack())

        val row = catalog.openingByMoves(listOf("e2e4")).getOrThrow()!!
        vm.openOpening(row)
        advanceUntilIdle()
        assertTrue(vm.state.value.canNavigateBack)
        assertTrue(vm.navigateBack())
        assertNull(vm.state.value.detail)
    }

    // --------------------------------------------------------------- position

    @Test
    fun theBoardStartsAtTheInitialPositionWithTheBooksFirstMoves() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        val state = vm.state.value
        assertNotNull(state.position)
        assertTrue(state.lineUci.isEmpty())
        assertTrue(state.matches.isEmpty())
        val firstMoves = state.continuations.map { it.uci }
        assertTrue(firstMoves.containsAll(listOf("e2e4", "d2d4", "g1f3", "c2c4")))
        assertEquals(firstMoves.distinct(), firstMoves)
    }

    @Test
    fun aMoveNamesTheLineAndOffersTheNextBookMoves() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.selectContinuation(vm.state.value.continuations.first { it.uci == "e2e4" })
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(listOf("e2e4"), state.lineUci)
        assertEquals("King's Pawn Game", state.lineOpeningName)
        assertEquals("B00", state.lineEco)
        assertEquals("1. e4", state.lineSan)
        assertTrue(state.continuations.any { it.san == "c5" })
        assertTrue(state.canGoBack)

        vm.back()
        advanceUntilIdle()
        assertTrue(vm.state.value.lineUci.isEmpty())
        assertTrue(vm.state.value.canGoForward)
    }

    @Test
    fun tappingTheBoardPlaysOnlyLegalMoves() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onSquareClick("e2")
        assertEquals("e2", vm.state.value.selectedSquare)
        assertTrue(vm.state.value.legalDestinations.contains("e4"))

        vm.onSquareClick("e4")
        advanceUntilIdle()

        assertEquals(listOf("e2e4"), vm.state.value.lineUci)
        assertNull(vm.state.value.selectedSquare)

        // Tapping an empty square selects nothing.
        vm.onSquareClick("e5")
        assertNull(vm.state.value.selectedSquare)
    }

    @Test
    fun aTransposedLineFindsBothOpeningsAndSaysWhy() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        // The one transposition the shipped book stores: 1. e4 e5 2. f4 exf4 3. Nc3 is also
        // 1. Nc3 e5 2. f4 exf4 3. e4.
        val line = listOf("e2e4", "e7e5", "f2f4", "e5f4", "b1c3")
        line.forEach { uci ->
            vm.selectContinuation(vm.state.value.continuations.first { it.uci == uci })
            advanceUntilIdle()
        }

        val state = vm.state.value
        assertEquals(line, state.lineUci)
        assertEquals(2, state.matches.size)
        val mason = state.matches.first { it.opening.name.contains("Mason-Keres") }
        val vanGeet = state.matches.first { it.opening.name.contains("Nowokunski") }
        assertEquals("Same move order as the board", mason.note)
        assertEquals("Same position in another move order", vanGeet.note)
    }

    @Test
    fun aPositionNoStoredOpeningReachesHasNoMatchesButKeepsTheName() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.selectContinuation(vm.state.value.continuations.first { it.uci == "h2h3" })
        advanceUntilIdle()
        assertEquals("Clemenz Opening", vm.state.value.lineOpeningName)

        // 1... h6 is off the book: no row reaches it, and no move continues from it.
        vm.onSquareClick("h7")
        vm.onSquareClick("h6")
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(state.matches.isEmpty())
        assertFalse(state.matchesLoading)
        assertTrue(state.continuations.isEmpty())
        assertEquals("Clemenz Opening", state.lineOpeningName)
    }

    @Test
    fun exploringAnOpeningLoadsItsLineIntoTheBoard() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val row = catalog.openingByMoves(listOf("e2e4", "c7c5")).getOrThrow()!!

        vm.openOpening(row)
        advanceUntilIdle()
        vm.exploreOpening(row)
        advanceUntilIdle()

        val state = vm.state.value
        assertNull(state.detail)
        assertEquals(OpeningsSection.POSITION, state.section)
        assertEquals(listOf("e2e4", "c7c5"), state.lineUci)
        assertEquals("Sicilian Defense", state.lineOpeningName)
        assertEquals("Sicilian Defense", state.matches.single().opening.name)
        assertEquals("Same move order as the board", state.matches.single().note)
    }

    @Test
    fun relationshipDescribesHowARowRelatesToTheBoard() {
        val row = summary(id = 1, moves = listOf("e2e4", "c7c5"))
        assertEquals("Same move order as the board", relationship(row, listOf("e2e4", "c7c5")))
        assertEquals(
            "Same position in another move order",
            relationship(row, listOf("c2c4", "e7e6")),
        )
        assertEquals("Reached earlier, in 2 moves", relationship(row, listOf("e2e4", "c7c5", "g1f3")))
    }

    private fun summary(id: Long, moves: List<String>) = OpeningSummary(
        id = id,
        eco = "B20",
        ecoVolume = "B",
        family = "Sicilian Defense",
        variation = null,
        name = "Sicilian Defense",
        pgn = "1. e4 c5",
        uciMoves = moves,
        epd = "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq c6",
        plies = moves.size,
        posKey = "0".repeat(32),
        parentKey = "1".repeat(32),
    )

    /** Counts the searches so the debounce can be observed. */
    private class CountingCatalog(private val delegate: OpeningCatalog) : OpeningCatalog by delegate {
        var searches = 0

        override suspend fun searchCatalogue(
            query: String,
            limit: Int,
            offset: Int,
        ): Result<List<OpeningSummary>> {
            searches++
            return delegate.searchCatalogue(query, limit, offset)
        }
    }

    /** Fails the first catalogue read so the error state and its retry can be exercised. */
    private class FlakyCatalog(private val delegate: OpeningCatalog) : OpeningCatalog by delegate {
        private var failures = 1

        override suspend fun ecoVolumes(): Result<List<com.lokeachess.core.chess.catalog.EcoVolumeSummary>> {
            if (failures > 0) {
                failures--
                return Result.failure(IllegalStateException("the book is missing"))
            }
            return delegate.ecoVolumes()
        }
    }
}
