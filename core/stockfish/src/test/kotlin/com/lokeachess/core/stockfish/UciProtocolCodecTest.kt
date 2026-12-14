package com.lokeachess.core.stockfish

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UciProtocolCodecTest {

    @Test
    fun formatsPositionAndGoCommandsAndRejectsInjection() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        assertEquals(
            "position fen $fen moves e2e4 e7e5 g1f3",
            UciProtocolCodec.formatPosition(fen, listOf("E2E4", "e7e5", "g1f3")),
        )

        val limits = EngineSearchLimits(
            depth = 12,
            moveTimeMs = 800L,
            whiteTimeMs = 15_000L,
            blackTimeMs = 14_000L,
            whiteIncrementMs = 500L,
            blackIncrementMs = 500L,
            multiPv = 2,
        )
        assertEquals(
            "go depth 12 movetime 800 wtime 15000 btime 14000 winc 500 binc 500",
            UciProtocolCodec.formatGo(limits),
        )

        assertThrows(IllegalArgumentException::class.java) {
            UciProtocolCodec.formatPosition("$fen\nquit")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UciProtocolCodec.formatPosition(fen, listOf("e2e4\nstop"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            UciProtocolCodec.formatPosition(fen, listOf("not-a-move"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            UciProtocolCodec.formatSetOption("Threads\r\n", "2")
        }
    }

    @Test
    fun canForceVariantOptionToResetFairyEngineToStandardChess() {
        val options = UciProtocolCodec.formatOptions(
            EngineConfiguration(skillLevel = 4, uciVariant = "chess"),
            includeVariantOption = true,
        )
        assertTrue(options.contains("setoption name UCI_Variant value chess"))
    }

    @Test
    fun formatsStrengthAndDifficultyOptions() {
        val casualOptions = UciProtocolCodec.formatOptions(EngineConfiguration.CASUAL)
        assertTrue(casualOptions.contains("setoption name Skill Level value 2"))
        assertTrue(casualOptions.contains("setoption name UCI_LimitStrength value true"))
        assertTrue(casualOptions.contains("setoption name UCI_Elo value 1350"))

        val maxOptions = UciProtocolCodec.formatOptions(EngineConfiguration.MAXIMUM)
        assertTrue(maxOptions.contains("setoption name Skill Level value 20"))
        assertTrue(maxOptions.contains("setoption name UCI_LimitStrength value false"))
        assertTrue(maxOptions.none { it.contains("UCI_Elo") })

        val negative = UciProtocolCodec.formatOptions(
            EngineConfiguration(skillLevel = -12, multiPv = 10, uciVariant = "crazyhouse"),
        )
        assertTrue(negative.contains("setoption name Skill Level value -12"))
        assertTrue(negative.contains("setoption name MultiPV value 10"))
        assertTrue(negative.contains("setoption name UCI_Variant value crazyhouse"))

        val chess960 = UciProtocolCodec.formatOptions(EngineConfiguration(chess960 = true))
        assertTrue(chess960.contains("setoption name UCI_Chess960 value true"))
    }

    @Test
    fun parsesHandshakeInfoPvAndBestMoveLines() {
        assertEquals(UciMessage.Id("name", "Stockfish 17.1"), UciProtocolCodec.parseLine("id name Stockfish 17.1"))
        assertEquals(UciMessage.Id("author", "the Stockfish developers"), UciProtocolCodec.parseLine("id author the Stockfish developers"))
        assertEquals(UciMessage.Option("Skill Level"), UciProtocolCodec.parseLine("option name Skill Level type spin default 20 min 0 max 20"))
        assertEquals(UciMessage.UciOk, UciProtocolCodec.parseLine("uciok"))
        assertEquals(UciMessage.ReadyOk, UciProtocolCodec.parseLine("readyok"))

        val infoString = UciProtocolCodec.parseLine("info string NNUE evaluation using nn-1c0000000000.nnue")
        assertTrue(infoString is UciMessage.Other)

        val pvLine = "info depth 14 seldepth 21 multipv 2 score mate -3 nodes 123456 nps 654321 time 190 pv g1f3 d7d5"
        val parsedPv = UciProtocolCodec.parseLine(pvLine) as UciMessage.InfoPv
        assertEquals(2, parsedPv.pv.multiPvIndex)
        assertEquals(14, parsedPv.pv.depth)
        assertEquals(21, parsedPv.pv.selectiveDepth)
        assertEquals(EngineScore.Mate(-3), parsedPv.pv.score)
        assertEquals(123456L, parsedPv.pv.nodes)
        assertEquals(654321L, parsedPv.pv.nps)
        assertEquals(190L, parsedPv.pv.timeMs)
        assertEquals(listOf("g1f3", "d7d5"), parsedPv.pv.pvMovesUci)

        val bm = UciProtocolCodec.parseLine("bestmove e2e4 ponder e7e5") as UciMessage.BestMove
        assertEquals("e2e4", bm.bestMoveUci)
        assertEquals("e7e5", bm.ponderMoveUci)

        val noPonder = UciProtocolCodec.parseLine("bestmove (none)") as UciMessage.BestMove
        assertEquals("(none)", noPonder.bestMoveUci)
        assertNull(noPonder.ponderMoveUci)
    }

    @Test
    fun validatesEngineConfigurationAndSearchLimits() {
        assertThrows(IllegalArgumentException::class.java) {
            EngineConfiguration(skillLevel = 25)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EngineConfiguration(limitStrength = true, uciElo = null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EngineConfiguration(limitStrength = true, uciElo = 4000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EngineSearchLimits()
        }
    }

    @Test
    fun rejectsMalformedBestmoveAndIgnoresMalformedMultipvOrPvLines() {
        assertThrows(StockfishError.InvalidResponse::class.java) {
            UciProtocolCodec.parseLine("bestmove")
        }
        assertThrows(StockfishError.InvalidResponse::class.java) {
            UciProtocolCodec.parseLine("bestmove ???")
        }
        assertThrows(StockfishError.InvalidResponse::class.java) {
            UciProtocolCodec.parseLine("bestmove e2e4 ponder ???")
        }
        assertThrows(StockfishError.InvalidResponse::class.java) {
            UciProtocolCodec.parseLine("bestmove e2e4 ponder")
        }

        // Malformed multipv / depth / pv lines must not produce a valid InfoPv
        assertTrue(UciProtocolCodec.parseLine("info depth 10 multipv 0 score cp 20 pv e2e4") is UciMessage.Other)
        assertTrue(UciProtocolCodec.parseLine("info depth 10 multipv -2 score cp 20 pv e2e4") is UciMessage.Other)
        assertTrue(UciProtocolCodec.parseLine("info depth 10 multipv abc score cp 20 pv e2e4") is UciMessage.Other)
        assertTrue(UciProtocolCodec.parseLine("info depth 0 multipv 1 score cp 20 pv e2e4") is UciMessage.Other)
        assertTrue(UciProtocolCodec.parseLine("info depth 10 multipv 1 score cp 20 pv badmove") is UciMessage.Other)
        assertTrue(UciProtocolCodec.parseLine("info depth ten score cp 20 pv e2e4") is UciMessage.Other)
    }
}
