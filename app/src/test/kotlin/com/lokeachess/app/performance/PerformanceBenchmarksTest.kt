package com.lokeachess.app.performance

import com.lokeachess.app.data.BoardPalettes
import com.lokeachess.app.data.ThemePalette
import com.lokeachess.app.data.formatClock
import com.lokeachess.app.ui.components.BoardGeometry
import com.lokeachess.app.data.ClockDisplayKey
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ChessClockController
import com.lokeachess.core.chess.clock.MonotonicTimeSource
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Measurements for the work that runs on every clock tick, every board recomposition and at
 * startup. Each test runs the previous implementation next to the current one in the same JVM,
 * so the printed numbers are directly comparable. The assertions guard behaviour, not timing.
 */
class PerformanceBenchmarksTest {
    private class FakeTimeSource(var nowMs: Long = 0L) : MonotonicTimeSource {
        override fun elapsedRealtimeMs(): Long = nowMs
    }

    private val startPosition: List<BoardPieceModel> = buildList {
        val backRank = listOf(
            ChessPieceRole.ROOK, ChessPieceRole.KNIGHT, ChessPieceRole.BISHOP, ChessPieceRole.QUEEN,
            ChessPieceRole.KING, ChessPieceRole.BISHOP, ChessPieceRole.KNIGHT, ChessPieceRole.ROOK,
        )
        backRank.forEachIndexed { file, role ->
            add(BoardPieceModel("${'a' + file}8", ChessPieceModel(ChessSide.BLACK, role)))
            add(BoardPieceModel("${'a' + file}7", ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN)))
            add(BoardPieceModel("${'a' + file}2", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)))
            add(BoardPieceModel("${'a' + file}1", ChessPieceModel(ChessSide.WHITE, role)))
        }
    }

    /** The formatter as it was before: locale-aware `String.format` per call. */
    private fun legacyFormatClock(millis: Long): String {
        val safe = millis.coerceAtLeast(0L)
        val totalSeconds = (safe + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    @Test
    fun clockTextFormattingIsFasterAndIdentical() {
        val values = LongArray(20_000) { it * 37L } + longArrayOf(0L, 1L, 999L, 1_000L, 59_999L, 3_599_999L, 3_600_000L)
        repeat(2) {
            val legacyNanos = timePerCall(values) { legacyFormatClock(it) }
            val currentNanos = timePerCall(values) { formatClock(it) }
            println(
                "formatClock: legacy ${"%.0f".format(legacyNanos)} ns/call, " +
                    "current ${"%.0f".format(currentNanos)} ns/call",
            )
        }
        for (value in values) {
            assertEquals(legacyFormatClock(value), formatClock(value))
        }
    }

    @Test
    fun boardSquarePassIsCheaper() {
        val legacyPieceAt: (String) -> ChessPieceModel? = { square ->
            val normalized = square.trim().lowercase()
            startPosition.firstOrNull { it.square == normalized }?.piece
        }
        val legacyParse: (String) -> Pair<Int, Int>? = { square ->
            val normalized = square.trim().lowercase()
            if (normalized.length != 2) {
                null
            } else {
                val file = normalized[0] - 'a'
                val rank = normalized[1] - '1'
                if (file !in 0 until 8 || rank !in 0 until 8) null else file to rank
            }
        }
        repeat(3) {
            val legacy = timePerBoardPass { square -> legacyPieceAt(square) != null && legacyParse(square) != null }
            val current = timePerBoardPass { square ->
                val piece = indexedPieces[square]
                piece != null && BoardGeometry.parseSquare(square) != null
            }
            println(
                "board square pass: legacy ${"%.1f".format(legacy)} us, " +
                    "current ${"%.1f".format(current)} us (64 squares x 200 boards)",
            )
        }
        for (row in 0 until 8) {
            for (column in 0 until 8) {
                val square = BoardGeometry.squareAtRenderPosition(row, column, flipped = false)!!
                assertEquals(
                    legacyPieceAt(square),
                    BoardGeometry.piecesBySquare(startPosition)[square],
                )
            }
        }
    }

    /** The previous mapping: a fresh [Regex] compiled for every palette name. */
    private fun legacyFromThemePalettes(palettes: List<ThemePalette>): List<com.lokeachess.app.data.BoardPalette> =
        palettes.mapNotNull { palette ->
            val background = BoardPalettes.parseHexColor(palette.background) ?: return@mapNotNull null
            val surface = BoardPalettes.parseHexColor(palette.surface) ?: return@mapNotNull null
            val primary = BoardPalettes.parseHexColor(palette.primary) ?: return@mapNotNull null
            val accent = BoardPalettes.parseHexColor(palette.accent) ?: return@mapNotNull null
            var light = if (BoardPalettes.relativeLuminance(background) >= BoardPalettes.relativeLuminance(surface)) {
                background
            } else {
                surface
            }
            var dark = if (light == background) surface else background
            if (kotlin.math.abs(BoardPalettes.relativeLuminance(light) - BoardPalettes.relativeLuminance(dark)) < 0.06f) {
                dark = primary
            }
            if (BoardPalettes.relativeLuminance(light) < BoardPalettes.relativeLuminance(dark)) {
                val swap = light
                light = dark
                dark = swap
            }
            com.lokeachess.app.data.BoardPalette(
                id = "palette_" + palette.name.lowercase()
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .ifBlank { "palette" },
                name = palette.name,
                category = palette.category,
                lightSquare = light,
                darkSquare = dark,
                highlight = accent,
                accent = accent,
                primary = primary,
                background = background,
                surface = surface,
                text = BoardPalettes.parseHexColor(palette.text) ?: com.lokeachess.core.designsystem.theme.LokeachessColors.LightOnSurface,
            )
        }

    @Test
    fun paletteCatalogueIsMappedOnce() {
        val palettes = readPalettes()
        assertTrue("palette catalogue should load", palettes.isNotEmpty())
        val json = Json { ignoreUnknownKeys = true }
        val text = paletteFile().readText()
        repeat(3) {
            val decodeNanos = timePerCall(Array(3) { text }) { json.decodeFromString<List<ThemePalette>>(it) }
            val mapNanos = timePerCall(Array(5) { palettes }) { BoardPalettes.fromThemePalettes(it) }
            println(
                "palette catalogue (${palettes.size} entries): decode ${"%.1f".format(decodeNanos / 1e6)} ms, " +
                    "map ${"%.1f".format(mapNanos / 1e6)} ms",
            )
        }
        val mapped = BoardPalettes.fromThemePalettes(palettes)
        assertTrue(mapped.isNotEmpty())
        assertEquals(mapped.size, BoardPalettes.fromThemePalettes(palettes).size)
        repeat(3) {
            val legacy = timePerCall(Array(5) { palettes }) { legacyFromThemePalettes(it) }
            val current = timePerCall(Array(5) { palettes }) { BoardPalettes.fromThemePalettes(it) }
            println(
                "palette mapping: legacy ${"%.2f".format(legacy / 1e6)} ms, " +
                    "current ${"%.2f".format(current / 1e6)} ms",
            )
        }
        assertEquals(legacyFromThemePalettes(palettes), mapped)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun clockTicksThatReachTheScreen() = runTest {
        val timeSource = FakeTimeSource(0L)
        val controller = ChessClockController(
            timeSource = timeSource,
            initialConfig = ChessClockConfig(baseTimeMs = 180_000L, incrementMs = 0L),
        )
        controller.startOrResume()
        var rawEmissions = 0
        var displayEmissions = 0
        var lastKey: ClockDisplayKey? = null
        val collector = launch {
            controller.clockFlow.collect { snapshot ->
                rawEmissions++
                val key = ClockDisplayKey.of(snapshot)
                if (key != lastKey) {
                    lastKey = key
                    displayEmissions++
                }
            }
        }
        val ticker = launch { controller.startTicker(this) }
        repeat(30) {
            advanceTimeBy(100L)
            timeSource.nowMs += 100L
            controller.currentSnapshot()
        }
        ticker.cancel()
        collector.cancel()
        println("clock over 3 s: engine emissions=$rawEmissions, state updates after filtering=$displayEmissions")
        assertEquals(30, rawEmissions)
        assertEquals(3, displayEmissions)
    }

    private val indexedPieces = BoardGeometry.piecesBySquare(startPosition)

    private fun timePerBoardPass(pass: (String) -> Boolean): Double {
        var matched = 0
        val startedAt = System.nanoTime()
        repeat(200) {
            for (row in 0 until 8) {
                for (column in 0 until 8) {
                    val square = BoardGeometry.squareAtRenderPosition(row, column, flipped = false) ?: continue
                    if (pass(square)) matched++
                }
            }
        }
        val elapsed = System.nanoTime() - startedAt
        assertEquals(200 * 32, matched)
        return elapsed / 200.0 / 1_000.0
    }

    private inline fun <T, R> timePerCall(values: Array<T>, call: (T) -> R): Double {
        val startedAt = System.nanoTime()
        for (value in values) {
            call(value)
        }
        return (System.nanoTime() - startedAt).toDouble() / values.size
    }

    private fun timePerCall(values: LongArray, call: (Long) -> String): Double {
        var checksum = 0
        val startedAt = System.nanoTime()
        for (value in values) {
            checksum += call(value).length
        }
        val elapsed = System.nanoTime() - startedAt
        assertTrue(checksum > 0)
        return elapsed.toDouble() / values.size
    }

    private fun readPalettes(): List<ThemePalette> {
        val json = Json { ignoreUnknownKeys = true }
        return json.decodeFromString<List<ThemePalette>>(paletteFile().readText())
    }

    private fun paletteFile(): File {
        var directory: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (directory != null) {
            val candidate = File(directory, "assets/themes/palettes.json")
            if (candidate.isFile) return candidate
            directory = directory.parentFile
        }
        throw AssertionError("assets/themes/palettes.json not found from ${System.getProperty("user.dir")}")
    }
}
