package com.lokeachess.core.database.repertoire

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.chess.repertoire.RepertoireEntryKind
import com.lokeachess.core.chess.repertoire.RepertoireError
import com.lokeachess.core.chess.repertoire.SaveEntryOutcome
import com.lokeachess.core.chess.repertoire.StudyState
import com.lokeachess.core.database.LokeachessDatabase
import com.lokeachess.core.database.LokeachessDatabaseFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
import java.io.File

/**
 * The repertoire store against a real Room database: duplicate guards, cascade deletes, defaults,
 * the study counters and reopening the file. The schema is the migrated one, so the SQL is
 * exercised rather than a fake.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepertoireStoreTest {

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var database: LokeachessDatabase
    private lateinit var store: RoomRepertoireStore
    private var now = 1_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbFile = File(context.filesDir, "repertoire_${System.nanoTime()}.db")
        openDatabase()
    }

    private fun openDatabase() {
        database = LokeachessDatabaseFactory.build(context, dbFile.absolutePath)
        store = RoomRepertoireStore(database.repertoireDao(), clock = { now })
    }

    @After
    fun tearDown() {
        database.close()
        dbFile.delete()
    }

    @Test
    fun aRepertoireIsCreatedWithTheTypedNameAndColour() = runTest {
        val created = store.createRepertoire("Main White", RepertoireColor.WHITE, category = " Main ")

        val repertoire = created.getOrThrow()
        assertTrue(repertoire.id > 0)
        assertEquals("Main White", repertoire.name)
        assertEquals(RepertoireColor.WHITE, repertoire.color)
        assertEquals("Main", repertoire.category)
        assertTrue(repertoire.isDefault)
        assertEquals(listOf("Main White"), store.observeRepertoires().first().map { it.name })
    }

    @Test
    fun twoRepertoiresCannotShareANameWhateverTheCase() = runTest {
        store.createRepertoire("Sicilian", RepertoireColor.BLACK).getOrThrow()

        val second = store.createRepertoire("  sicilian ", RepertoireColor.WHITE)

        assertEquals(RepertoireError.DuplicateName, second.exceptionOrNull())
        assertEquals(1, store.observeRepertoires().first().size)
    }

    @Test
    fun aBlankNameIsRefused() = runTest {
        assertEquals(
            RepertoireError.BlankName,
            store.createRepertoire("   ", RepertoireColor.WHITE).exceptionOrNull(),
        )
    }

    @Test
    fun theFirstRepertoireOfAColourBecomesItsDefaultAndTheFlagStaysInsideTheColour() = runTest {
        val white = store.createRepertoire("White main", RepertoireColor.WHITE).getOrThrow()
        val black = store.createRepertoire("Black main", RepertoireColor.BLACK).getOrThrow()
        val whiteBlitz = store.createRepertoire("White blitz", RepertoireColor.WHITE).getOrThrow()

        assertTrue(white.isDefault)
        assertTrue(black.isDefault)
        assertFalse(whiteBlitz.isDefault)

        store.setDefaultRepertoire(whiteBlitz.id).getOrThrow()

        val repertoires = store.observeRepertoires().first()
        assertEquals(
            listOf("Black main", "White blitz"),
            repertoires.filter { it.isDefault }.map { it.name },
        )
        assertFalse(repertoires.single { it.name == "White main" }.isDefault)
    }

    @Test
    fun renamingKeepsTheTypedSpellingAndRefusesAClash() = runTest {
        val first = store.createRepertoire("White main", RepertoireColor.WHITE).getOrThrow()
        store.createRepertoire("Other", RepertoireColor.WHITE).getOrThrow()

        store.updateRepertoire(first.id, "  Main Repertoire ", "Tournament", "notes").getOrThrow()
        val renamed = store.repertoire(first.id)
        assertEquals("Main Repertoire", renamed?.name)
        assertEquals("Tournament", renamed?.category)
        assertEquals("notes", renamed?.description)

        val clash = store.updateRepertoire(first.id, "OTHER", null, null)
        assertEquals(RepertoireError.DuplicateName, clash.exceptionOrNull())
    }

    @Test
    fun savingACatalogueOpeningStoresItsLineAndKeys() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()

        val outcome = store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow()

        val saved = (outcome as SaveEntryOutcome.Saved).entry
        assertEquals(RepertoireEntryKind.CATALOG, saved.kind)
        assertEquals("Sicilian Defense", saved.name)
        assertEquals(listOf("e2e4", "c7c5"), saved.uciMoves)
        assertEquals("e2e4 c7c5", saved.lineKey)
        assertEquals("pos-sicilian", saved.posKey)
        assertEquals("pos-e4", saved.parentKey)
        assertEquals(StudyState.NOT_STUDIED, saved.studyState)
        assertEquals(1, store.entries(repertoire.id).size)
    }

    @Test
    fun theSameLineCannotBeSavedTwiceIntoOneRepertoire() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow()

        val second = store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow()

        assertTrue(second is SaveEntryOutcome.Duplicate)
        assertEquals(1, store.entries(repertoire.id).size)
    }

    @Test
    fun theSameOpeningMayLiveInAWhiteAndABlackRepertoire() = runTest {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val black = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()

        store.saveCatalogOpening(white.id, sicilian()).getOrThrow()
        val second = store.saveCatalogOpening(black.id, sicilian()).getOrThrow()

        assertTrue(second is SaveEntryOutcome.Saved)
        assertEquals(1, store.entries(white.id).size)
        assertEquals(1, store.entries(black.id).size)
    }

    @Test
    fun aCustomLineKeepsItsOwnStartPositionAndName() = runTest {
        val repertoire = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()

        val outcome = store.saveCustomLine(
            repertoireId = repertoire.id,
            name = "My line",
            initialFen = "custom fen",
            uciMoves = listOf("e2e4", "c7c5", "g1f3"),
            posKey = "pos-open",
            parentKey = "pos-sicilian",
        ).getOrThrow()

        val saved = (outcome as SaveEntryOutcome.Saved).entry
        assertEquals(RepertoireEntryKind.CUSTOM, saved.kind)
        assertEquals("My line", saved.name)
        assertEquals("custom fen", saved.initialFen)
        assertNull(saved.openingId)
        assertNull(saved.eco)
    }

    @Test
    fun anEmptyCustomLineIsRefused() = runTest {
        val repertoire = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()

        val outcome = store.saveCustomLine(repertoire.id, "Nothing", null, emptyList(), "p", "q")

        assertEquals(RepertoireError.EmptyLine, outcome.exceptionOrNull())
    }

    @Test
    fun notesLabelsAndFavouriteSurviveAReopen() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry

        store.updateEntry(
            entry.id,
            notes = " Play Nf3 first ",
            labels = listOf("Sharp", "main line", "sharp"),
            favourite = true,
        ).getOrThrow()

        database.close()
        openDatabase()

        val reloaded = store.entry(entry.id)!!
        assertEquals("Play Nf3 first", reloaded.notes)
        assertEquals(listOf("Sharp", "main line"), reloaded.labels)
        assertTrue(reloaded.isFavourite)
    }

    @Test
    fun anEmptyNoteClearsTheOldOne() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.updateEntry(entry.id, notes = "first").getOrThrow()

        store.updateEntry(entry.id, notes = "   ").getOrThrow()

        assertNull(store.entry(entry.id)?.notes)
    }

    @Test
    fun aStudySessionMovesTheStateAndCountsTheLine() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry

        store.recordStudy(entry.id, StudyState.LEARNING, 2_000L).getOrThrow()
        store.recordStudy(entry.id, StudyState.CONFIDENT, 3_000L).getOrThrow()

        val studied = store.entry(entry.id)!!
        assertEquals(StudyState.CONFIDENT, studied.studyState)
        assertEquals(2, studied.studiedCount)
        assertEquals(3_000L, studied.lastStudiedAtEpochMs)
        assertEquals(
            listOf(StudyState.LEARNING, StudyState.CONFIDENT),
            store.studyEvents(entry.id).map { it.state },
        )
    }

    @Test
    fun progressCountsTheSavedLinesAndTheLastStudyDate() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val e4 = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        val custom = (
            store.saveCustomLine(repertoire.id, "Mine", null, listOf("d2d4"), "p", "q")
                .getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.recordStudy(e4.id, StudyState.PRACTICED, 4_000L).getOrThrow()

        val progress = store.progress(repertoire.id)

        assertEquals(2, progress.totalEntries)
        assertEquals(1, progress.catalogEntries)
        assertEquals(1, progress.customEntries)
        assertEquals(1, progress.studiedEntries)
        assertEquals(50, progress.studiedPercent)
        assertEquals(4_000L, progress.lastStudiedAtEpochMs)
        assertEquals(1, progress.byState[StudyState.NOT_STUDIED])
        assertEquals(custom.id, store.entries(repertoire.id).single { it.kind == RepertoireEntryKind.CUSTOM }.id)
    }

    @Test
    fun movingALineKeepsItOnceAndRefusesADuplicate() = runTest {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val black = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()
        val entry = (
            store.saveCatalogOpening(white.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry

        store.moveEntry(entry.id, black.id).getOrThrow()

        assertTrue(store.entries(white.id).isEmpty())
        assertEquals(black.id, store.entries(black.id).single().repertoireId)

        // A second copy in the target blocks a further move instead of duplicating it.
        val copy = (
            store.saveCatalogOpening(white.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        val blocked = store.moveEntry(copy.id, black.id).getOrThrow()
        assertTrue(blocked is SaveEntryOutcome.Duplicate)
        assertEquals(1, store.entries(black.id).size)
    }

    @Test
    fun movingALineTakesItsStudyHistoryWithIt() = runTest {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val black = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()
        val entry = (
            store.saveCatalogOpening(white.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.recordStudy(entry.id, StudyState.LEARNING, 5_000L).getOrThrow()

        store.moveEntry(entry.id, black.id).getOrThrow()

        val events = store.studyEvents(entry.id)
        assertEquals(1, events.size)
        assertEquals(black.id, events.single().repertoireId)
    }

    @Test
    fun movingALineIntoItsOwnRepertoireIsRefused() = runTest {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(white.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry

        assertEquals(RepertoireError.SameRepertoire, store.moveEntry(entry.id, white.id).exceptionOrNull())
    }

    @Test
    fun deletingARepertoireTakesItsLinesAndTheirHistory() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.recordStudy(entry.id, StudyState.LEARNING, 6_000L).getOrThrow()

        store.deleteRepertoire(repertoire.id).getOrThrow()

        assertTrue(store.observeRepertoires().first().isEmpty())
        assertNull(store.entry(entry.id))
        assertTrue(store.studyEvents(entry.id).isEmpty())
        assertEquals(0, database.repertoireDao().repertoireCountOfColour("WHITE"))
    }

    @Test
    fun deletingALineTakesItsHistoryAndLeavesTheRepertoire() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.recordStudy(entry.id, StudyState.LEARNING, 7_000L).getOrThrow()

        store.deleteEntry(entry.id).getOrThrow()

        assertNull(store.entry(entry.id))
        assertTrue(store.studyEvents(entry.id).isEmpty())
        assertNotNull(store.repertoire(repertoire.id))
    }

    @Test
    fun deletingAMissingRepertoireIsReportedNotThrown() = runTest {
        assertEquals(RepertoireError.NotFound, store.deleteRepertoire(404L).exceptionOrNull())
        assertEquals(RepertoireError.NotFound, store.deleteEntry(404L).exceptionOrNull())
    }

    @Test
    fun aCorruptStudyStateFallsBackToNotStudied() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        database.openHelper.writableDatabase.execSQL(
            "UPDATE repertoire_entries SET study_state = 'BROKEN', kind = 'BROKEN' WHERE id = ${entry.id}",
        )

        val reloaded = store.entry(entry.id)!!

        assertEquals(StudyState.NOT_STUDIED, reloaded.studyState)
        assertEquals(RepertoireEntryKind.CUSTOM, reloaded.kind)
    }

    @Test
    fun theEntriesOfOneRepertoireAreObservedSeparately() = runTest {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val black = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()
        store.saveCatalogOpening(white.id, sicilian()).getOrThrow()
        store.saveCatalogOpening(black.id, sicilian()).getOrThrow()

        assertEquals(1, store.observeEntries(white.id).first().size)
        assertEquals(black.id, store.observeEntries(black.id).first().single().repertoireId)
    }

    @Test
    fun resettingAStudyClearsTheCountersAndKeepsTheHistory() = runTest {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.recordStudy(entry.id, StudyState.CONFIDENT, 8_000L).getOrThrow()

        store.resetStudy(entry.id).getOrThrow()

        val reset = store.entry(entry.id)!!
        assertEquals(StudyState.NOT_STUDIED, reset.studyState)
        assertEquals(0, reset.studiedCount)
        assertNull(reset.lastStudiedAtEpochMs)
        assertFalse(reset.studied)
        // The session is still on record; only the line's own counters were cleared.
        assertEquals(1, store.studyEvents(entry.id).size)
    }

    @Test
    fun theOverviewCountsEveryRepertoireWithoutLoadingItsLines() = runTest {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val black = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()
        val entry = (
            store.saveCatalogOpening(white.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.saveCustomLine(white.id, "Mine", null, listOf("d2d4"), "p", "q").getOrThrow()
        store.recordStudy(entry.id, StudyState.LEARNING, 9_000L).getOrThrow()

        val overview = store.progressOfAll()

        // A repertoire with no lines has no row to count, so the caller defaults it to empty.
        assertEquals(setOf(white.id), overview.keys)
        val whiteProgress = overview.getValue(white.id)
        assertEquals(2, whiteProgress.totalEntries)
        assertEquals(1, whiteProgress.catalogEntries)
        assertEquals(1, whiteProgress.customEntries)
        assertEquals(1, whiteProgress.studiedEntries)
        assertEquals(1, whiteProgress.byState[StudyState.LEARNING])
        assertEquals(9_000L, whiteProgress.lastStudiedAtEpochMs)
        assertFalse(overview.containsKey(black.id))
    }

    private fun sicilian() = OpeningSummary(
        id = 42,
        eco = "B20",
        ecoVolume = "B",
        family = "Sicilian Defense",
        variation = null,
        name = "Sicilian Defense",
        pgn = "1. e4 c5",
        uciMoves = listOf("e2e4", "c7c5"),
        epd = "epd",
        plies = 2,
        posKey = "pos-sicilian",
        parentKey = "pos-e4",
    )
}
