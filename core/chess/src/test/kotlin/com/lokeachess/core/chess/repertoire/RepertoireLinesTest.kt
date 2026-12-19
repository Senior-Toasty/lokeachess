package com.lokeachess.core.chess.repertoire

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pure half of repertoires: the duplicate key, the labels, the tree, the preparation counts
 * and the game comparison. No database and no chess rules are involved, which is the point: the
 * keys come from the replay that saved the line.
 */
class RepertoireLinesTest {

    @Test
    fun theLineKeyIsTheStoredUciForm() {
        assertEquals("e2e4 c7c5", RepertoireLines.keyOf(listOf("E2E4", " c7c5 ")))
        assertEquals("", RepertoireLines.keyOf(emptyList()))
        assertEquals(listOf("e2e4", "c7c5"), RepertoireLines.movesOf("e2e4 c7c5"))
    }

    @Test
    fun theNameKeyIgnoresCaseAndSpacing() {
        assertEquals("main white", RepertoireLines.nameKey("  Main   White "))
        assertEquals(RepertoireLines.nameKey("Sicilian"), RepertoireLines.nameKey(" sicilian "))
    }

    @Test
    fun labelsAreTrimmedDeduplicatedAndKeptInOrder() {
        // The first spelling the player used is kept; later duplicates only differ by case.
        assertEquals(
            listOf("Sharp", "main LINE"),
            RepertoireLines.parseLabelInput(" Sharp ,, main LINE,sharp "),
        )
        assertEquals("Sharp,main line", RepertoireLines.formatLabels(listOf("Sharp", "main line", "SHARP")))
        assertEquals(listOf("Sharp", "Main line"), RepertoireLines.labelsOf("Sharp,Main line"))
        assertTrue(RepertoireLines.labelsOf(null).isEmpty())
        assertTrue(RepertoireLines.labelsOf("  ").isEmpty())
    }

    @Test
    fun aLineIsAChildOfTheSavedLineItContinues() {
        val e4 = entry(1, "e2e4", "e4", "start")
        val sicilian = entry(2, "e2e4 c7c5", "sicilian", e4.posKey)
        val openSicilian = entry(3, "e2e4 c7c5 g1f3", "open", sicilian.posKey)
        val d4 = entry(4, "d2d4", "d4", "start")

        val roots = RepertoireLines.forest(listOf(openSicilian, sicilian, e4, d4))

        // Roots are ordered by length then name, so the tree is stable between loads.
        assertEquals(listOf("d4", "e4"), roots.map { it.entry.name })
        val e4Node = roots.single { it.entry.name == "e4" }
        assertEquals(listOf("sicilian"), e4Node.children.map { it.entry.name })
        assertEquals(listOf("open"), e4Node.children.single().children.map { it.entry.name })
        assertEquals(3, e4Node.flatten().size)
    }

    @Test
    fun aLineWhoseParentIsNotSavedIsARoot() {
        val orphan = entry(1, "e2e4 c7c5 g1f3", "open", "missing-parent")
        val roots = RepertoireLines.forest(listOf(orphan))
        assertEquals(1, roots.size)
        assertEquals("open", roots.single().entry.name)
        assertTrue(RepertoireLines.forest(emptyList()).isEmpty())
    }

    @Test
    fun progressCountsOnlyWhatThePlayerDid() {
        val entries = listOf(
            entry(1, "e2e4", "e4", "start").copy(kind = RepertoireEntryKind.CATALOG, isFavourite = true),
            entry(2, "d2d4", "d4", "start").copy(studyState = StudyState.LEARNING, studiedCount = 1, lastStudiedAtEpochMs = 50),
            entry(3, "c2c4", "c4", "start").copy(
                kind = RepertoireEntryKind.CUSTOM,
                studyState = StudyState.CONFIDENT,
                studiedCount = 3,
                lastStudiedAtEpochMs = 90,
            ),
        )

        val progress = RepertoireLines.progress(7, entries)

        assertEquals(7, progress.repertoireId)
        assertEquals(3, progress.totalEntries)
        assertEquals(2, progress.catalogEntries)
        assertEquals(1, progress.customEntries)
        assertEquals(2, progress.studiedEntries)
        assertEquals(1, progress.favouriteEntries)
        assertEquals(1, progress.confidentEntries)
        assertEquals(66, progress.studiedPercent)
        assertEquals(90L, progress.lastStudiedAtEpochMs)
        assertEquals(1, progress.byState[StudyState.NOT_STUDIED])
    }

    @Test
    fun anEmptyRepertoireHasNoProgressAtAll() {
        val progress = RepertoireLines.progress(3, emptyList())
        assertEquals(3, progress.repertoireId)
        assertEquals(0, progress.totalEntries)
        assertEquals(0, progress.studiedPercent)
        assertNull(progress.lastStudiedAtEpochMs)
    }

    @Test
    fun aGameInsideTheRepertoireReportsTheDeepestLine() {
        val e4 = entry(1, "e2e4", "e4", "start")
        val sicilian = entry(2, "e2e4 c7c5", "sicilian", e4.posKey)

        val comparison = RepertoireLines.compareGame(
            listOf("e2e4", "c7c5"),
            listOf(sicilian, e4),
        )

        assertTrue(comparison.stayedInRepertoire)
        assertNull(comparison.leftAtPly)
        assertEquals(2, comparison.matchedPlies)
        assertEquals("sicilian", comparison.matchedEntry?.name)
        assertTrue(comparison.repertoireMoves.isEmpty())
    }

    @Test
    fun aGameThatLeavesTheRepertoireSaysWhereAndWhatWasPrepared() {
        val e4 = entry(1, "e2e4", "e4", "start")
        val sicilian = entry(2, "e2e4 c7c5", "sicilian", e4.posKey)

        val comparison = RepertoireLines.compareGame(
            listOf("e2e4", "e7e5", "g1f3"),
            listOf(sicilian, e4),
        )

        assertFalse(comparison.stayedInRepertoire)
        assertEquals(1, comparison.leftAtPly)
        assertEquals("e7e5", comparison.playedMoveUci)
        assertEquals(listOf("c7c5"), comparison.repertoireMoves)
        assertEquals(1, comparison.matchedPlies)
        assertEquals("e4", comparison.matchedEntry?.name)
    }

    @Test
    fun aGameThatLeavesAtTheFirstMoveHasNoPreparedMove() {
        val comparison = RepertoireLines.compareGame(
            listOf("d2d4"),
            listOf(entry(1, "e2e4", "e4", "start")),
        )

        assertEquals(0, comparison.leftAtPly)
        assertEquals("d2d4", comparison.playedMoveUci)
        // The repertoire had a move at the first position; that is what the card shows.
        assertEquals(listOf("e2e4"), comparison.repertoireMoves)
        assertNull(comparison.matchedEntry)
    }

    @Test
    fun aShorterGameIsStillInsideTheRepertoire() {
        val comparison = RepertoireLines.compareGame(
            listOf("e2e4"),
            listOf(entry(1, "e2e4 c7c5 g1f3", "open", "start")),
        )

        assertTrue(comparison.stayedInRepertoire)
        assertEquals(1, comparison.matchedPlies)
        // The line is longer than the game, so no saved line was reached exactly.
        assertNull(comparison.matchedEntry)
    }

    @Test
    fun theFilterCombinesFavouritesLabelStateAndText() {
        val sharp = entry(1, "e2e4", "Sicilian Najdorf", "start").copy(
            isFavourite = true,
            labels = listOf("Sharp"),
            studyState = StudyState.LEARNING,
            notes = "Remember the English Attack",
        )
        val quiet = entry(2, "d2d4", "Queen's Gambit", "start").copy(labels = listOf("Quiet"))
        val entries = listOf(sharp, quiet)

        assertEquals(listOf(sharp), RepertoireLines.filter(entries, favouritesOnly = true))
        assertEquals(listOf(sharp), RepertoireLines.filter(entries, label = "sharp"))
        assertEquals(listOf(sharp), RepertoireLines.filter(entries, state = StudyState.LEARNING))
        assertEquals(listOf(sharp), RepertoireLines.filter(entries, query = "english"))
        assertEquals(listOf(quiet), RepertoireLines.filter(entries, query = "gambit"))
        assertEquals(entries, RepertoireLines.filter(entries))
    }

    private fun entry(id: Long, uci: String, name: String, parentKey: String) = RepertoireEntry(
        id = id,
        repertoireId = 1,
        kind = RepertoireEntryKind.CATALOG,
        openingId = id,
        eco = "B90",
        name = name,
        initialFen = null,
        uciMoves = uci.split(' '),
        posKey = "key-$name",
        parentKey = parentKey,
        notes = null,
        labels = emptyList(),
        isFavourite = false,
        studyState = StudyState.NOT_STUDIED,
        studiedCount = 0,
        lastStudiedAtEpochMs = null,
        createdAtEpochMs = id,
        updatedAtEpochMs = id,
    )
}
