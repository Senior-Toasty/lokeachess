package com.lokeachess.core.chess.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpeningSearchTest {

    @Test
    fun foldingMatchesTheGeneratorsSearchKey() {
        assertEquals("sicilian defense", OpeningSearch.fold("Sicilian Defense"))
        assertEquals("reti opening", OpeningSearch.fold("Réti Opening"))
        assertEquals("anderssen s opening", OpeningSearch.fold("Anderssen's Opening"))
        assertEquals("king s indian defense", OpeningSearch.fold("King's Indian Defense"))
        assertEquals("nimzo indian defense", OpeningSearch.fold("Nimzo-Indian Defense"))
        assertEquals("b90", OpeningSearch.fold("B90"))
        assertEquals("", OpeningSearch.fold("   "))
        assertEquals("", OpeningSearch.fold("!!!"))
    }

    @Test
    fun lettersThatDoNotDecomposeAreFoldedExplicitly() {
        assertEquals("sosonko", OpeningSearch.fold("Sošonko"))
        assertEquals("ae", OpeningSearch.fold("Æ"))
        assertEquals("ae", OpeningSearch.fold("æ"))
        assertEquals("ss", OpeningSearch.fold("ß"))
        assertEquals("strand", OpeningSearch.fold("Strand"))
    }

    @Test
    fun britishAndAmericanSpellingsReachTheSameWord() {
        assertEquals(OpeningSearch.fold("Sicilian Defense"), OpeningSearch.fold("Sicilian Defence"))
        assertEquals(OpeningSearch.fold("Center Game"), OpeningSearch.fold("Centre Game"))
        assertEquals("sicilian defense", OpeningSearch.fold("Sicilian Defence"))
    }

    @Test
    fun theCompactFoldIgnoresPunctuationAndSpacing() {
        assertEquals("anderssensopening", OpeningSearch.foldCompact("Anderssen's Opening"))
        assertEquals("anderssensopening", OpeningSearch.foldCompact("Anderssens Opening"))
        assertEquals("siciliandefense", OpeningSearch.foldCompact("Sicilian Defense"))
    }

    @Test
    fun ecoPrefixesAreRecognised() {
        assertEquals("A", OpeningSearch.ecoPrefix("a"))
        assertEquals("B9", OpeningSearch.ecoPrefix(" b9 "))
        assertEquals("C42", OpeningSearch.ecoPrefix("c42"))
        assertNull(OpeningSearch.ecoPrefix("F00"))
        assertNull(OpeningSearch.ecoPrefix("B999"))
        assertNull(OpeningSearch.ecoPrefix("BX"))
        assertNull(OpeningSearch.ecoPrefix("B9X"))
        assertNull(OpeningSearch.ecoPrefix("sicilian"))
        assertNull(OpeningSearch.ecoPrefix(""))
    }

    @Test
    fun ecoRangesCoverTheWholePrefix() {
        assertEquals("B00" to "B99", OpeningSearch.ecoRange("B"))
        assertEquals("B90" to "B99", OpeningSearch.ecoRange("B9"))
        assertEquals("B90" to "B90", OpeningSearch.ecoRange("B90"))
    }
}
