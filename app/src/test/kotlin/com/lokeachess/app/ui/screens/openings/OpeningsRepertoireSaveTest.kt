package com.lokeachess.app.ui.screens.openings

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.CatalogOpeningRecognizer
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.database.LokeachessDatabase
import com.lokeachess.core.database.LokeachessMigrations
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import com.lokeachess.core.database.repertoire.RoomRepertoireStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Saving from the explorer into a repertoire, against the shipped catalogue and a real
 * database: the book line becomes the catalogue opening, and a line the player walks further
 * becomes their own line.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpeningsRepertoireSaveTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var catalog: SqliteOpeningCatalog
    private lateinit var database: LokeachessDatabase
    private lateinit var store: RoomRepertoireStore
    private lateinit var viewModel: OpeningsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        context = ApplicationProvider.getApplicationContext()
        catalog = SqliteOpeningCatalog(context, ioDispatcher = Dispatchers.IO)
        database = Room.inMemoryDatabaseBuilder(context, LokeachessDatabase::class.java)
            .addMigrations(*LokeachessMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        store = RoomRepertoireStore(database.repertoireDao())
        viewModel = OpeningsViewModel(
            catalog = catalog,
            chessCore = FixtureChessGateway(),
            openingRecognizer = CatalogOpeningRecognizer(catalog),
            repertoireStore = store,
        )
    }

    @After
    fun tearDown() {
        database.close()
        catalog.close()
        Dispatchers.resetMain()
    }

    @Test
    fun theBookLineIsSavedAsTheCatalogueOpening() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val opening = openTheSicilian()

        viewModel.openSaveDialog()
        settle()
        val dialog = viewModel.state.value.saveDialog!!
        assertEquals(opening.name, dialog.opening.name)
        assertEquals(listOf(repertoire.name), dialog.targets.map { it.name })

        viewModel.saveToRepertoire(repertoire.id)
        settle()

        val entry = store.entries(repertoire.id).single()
        assertEquals(opening.name, entry.name)
        assertNull(entry.initialFen)
        assertEquals(opening.uciMoves, entry.uciMoves)
        assertNull(viewModel.state.value.saveDialog)
        assertEquals("Saved to \"White\".", viewModel.state.value.saveMessage)
    }

    @Test
    fun aLineWalkedPastTheBookIsSavedAsThePlayersOwnLine() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        openTheSicilian()

        viewModel.resetLine()
        settle()
        viewModel.onSquareClick("e2")
        viewModel.onSquareClick("e4")
        settle()
        assertEquals(listOf("e2e4"), viewModel.state.value.lineUci)

        viewModel.openSaveDialog()
        assertEquals(listOf("e2e4"), viewModel.state.value.saveDialog!!.lineUci)
        viewModel.saveToRepertoire(repertoire.id)
        settle()

        val entry = store.entries(repertoire.id).single()
        assertTrue(entry.name.endsWith("(my line)"))
        assertEquals(listOf("e2e4"), entry.uciMoves)
        assertNull(entry.initialFen)
    }

    @Test
    fun theSameLineTwiceIsReportedInsteadOfSaved() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        openTheSicilian()

        viewModel.openSaveDialog()
        viewModel.saveToRepertoire(repertoire.id)
        settle()
        viewModel.openSaveDialog()
        viewModel.saveToRepertoire(repertoire.id)
        settle()

        assertEquals(1, store.entries(repertoire.id).size)
        assertTrue(viewModel.state.value.saveMessage!!.contains("already"))
    }

    @Test
    fun theDialogSaysWhenThereIsNoRepertoireYet() = runTest(dispatcher) {
        openTheSicilian()

        viewModel.openSaveDialog()
        settle()

        assertTrue(viewModel.state.value.saveDialog!!.targets.isEmpty())
        viewModel.dismissSaveDialog()
        assertNull(viewModel.state.value.saveDialog)
    }

    /** Opens the two-ply Sicilian through the search screen. */
    private fun TestScope.openTheSicilian(): OpeningSummary {
        viewModel.onQueryChange("Sicilian Defense")
        viewModel.submitSearch()
        settle()
        val opening = viewModel.state.value.searchResults
            .first { it.uciMoves == listOf("e2e4", "c7c5") }
        viewModel.openOpening(opening)
        settle()
        return opening
    }

    /**
     * Waits for the view model to stop changing: the catalogue and the database work on their
     * own threads, so the state is the only thing worth waiting on.
     */
    private fun TestScope.settle() {
        var previous: OpeningsUiState? = null
        var stableChecks = 0
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            advanceUntilIdle()
            val current = viewModel.state.value
            if (current === previous) {
                if (++stableChecks >= 25) return
            } else {
                stableChecks = 0
                previous = current
            }
            Thread.sleep(4)
        }
    }
}
