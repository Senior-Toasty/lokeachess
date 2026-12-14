package com.lokeachess.core.stockfish

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class ProcessStockfishEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class ScriptedTransport(
        private val onCommand: (command: String, transport: ScriptedTransport) -> Unit,
    ) : StockfishTransport {
        val sentCommands = mutableListOf<String>()
        private val incoming = LinkedBlockingQueue<String>()
        @Volatile
        private var closed = false
        @Volatile
        private var eofReached = false
        @Volatile
        var exitCode: Int? = null

        override val isAlive: Boolean
            get() = !closed && !eofReached

        override fun sendLine(line: String) {
            synchronized(sentCommands) {
                sentCommands += line
            }
            onCommand(line, this)
        }

        override fun readLine(): String? {
            if (closed || eofReached) return null
            val next = try {
                incoming.take()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
            if (next == EOF_SENTINEL) {
                eofReached = true
                return null
            }
            return next
        }

        override fun exitCodeOrNull(): Int? = exitCode

        override fun close() {
            closed = true
            incoming.offer(EOF_SENTINEL)
        }

        fun emit(vararg lines: String) {
            lines.forEach { incoming.offer(it) }
        }

        fun simulateCrash(code: Int = 139) {
            exitCode = code
            incoming.offer(EOF_SENTINEL)
        }

        companion object {
            private const val EOF_SENTINEL = "__EOF__"
        }
    }

    private fun createDummyExecutable(): File {
        val file = tempFolder.newFile("libstockfish.so")
        file.writeText("#!/bin/sh\nexit 0\n")
        assertTrue(file.setExecutable(true))
        return file
    }

    @Test
    fun missingOrNonExecutableBinaryFailsGracefully() = runTest {
        val missing = File(tempFolder.root, "missing-libstockfish.so")
        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(missing),
        )
        val result = engine.initialize()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is StockfishError.BinaryNotFound)
        assertEquals(EngineLifecycleState.FAILED, engine.lifecycleState.value)
    }

    @Test
    fun handshakeTimeoutFailsInitializationAndResetsState() = runTest {
        val exe = createDummyExecutable()
        val hangingTransport = ScriptedTransport { _, _ ->
            // Never emits uciok
        }
        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = object : StockfishTransportFactory {
                override fun open(executablePath: String): StockfishTransport = hangingTransport
            },
            handshakeTimeoutMs = 150L,
        )

        val result = engine.initialize()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is StockfishError.InitializationFailed)
        assertEquals(EngineLifecycleState.FAILED, engine.lifecycleState.value)
    }

    @Test
    fun initializeConfigureSearchAndMultiPvWorkEndToEnd() = runTest {
        val exe = createDummyExecutable()
        lateinit var transport: ScriptedTransport
        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport {
                transport = ScriptedTransport { cmd, t ->
                    when {
                        cmd == "uci" -> t.emit(
                            "id name Stockfish 17.1",
                            "id author the Stockfish developers",
                            "option name Skill Level type spin default 20 min 0 max 20",
                            "option name UCI_LimitStrength type check default false",
                            "option name UCI_Elo type spin default 1320 min 1320 max 3190",
                            "option name MultiPV type spin default 1 min 1 max 5",
                            "uciok",
                        )
                        cmd == "isready" -> t.emit("readyok")
                        cmd.startsWith("go ") && transport.sentCommands.any { it.contains("MultiPV value 2") } -> {
                            t.emit(
                                "info depth 10 multipv 1 score cp 35 pv e2e4 e7e5",
                                "info depth 10 multipv 2 score cp 22 pv d2d4 d7d5",
                                "bestmove e2e4 ponder e7e5",
                            )
                        }
                        cmd.startsWith("go ") -> {
                            t.emit(
                                "info depth 8 multipv 1 score cp -18 pv c7c5 g1f3",
                                "bestmove c7c5 ponder g1f3",
                            )
                        }
                    }
                }
                return transport
            }
        }

        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = factory,
        )

        val info = engine.initialize(EngineConfiguration.CASUAL).getOrThrow()
        assertEquals("Stockfish 17.1", info.name)
        assertTrue("UCI_Elo" in info.supportedOptions)
        assertEquals(EngineLifecycleState.READY, engine.lifecycleState.value)
        assertTrue(transport.sentCommands.contains("setoption name Skill Level value 2"))
        assertTrue(transport.sentCommands.contains("setoption name UCI_LimitStrength value true"))
        assertTrue(transport.sentCommands.contains("setoption name UCI_Elo value 1350"))

        val moveResult = engine.findBestMove(
            fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
            config = EngineConfiguration.MAXIMUM,
        ).getOrThrow()
        assertEquals("c7c5", moveResult.bestMoveUci)
        assertEquals("g1f3", moveResult.ponderMoveUci)
        assertTrue(transport.sentCommands.contains("setoption name Skill Level value 20"))
        assertTrue(transport.sentCommands.contains("setoption name UCI_LimitStrength value false"))

        val analysis = engine.analyzePosition(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            limits = EngineSearchLimits(depth = 10, multiPv = 2),
        ).getOrThrow()
        assertEquals(2, analysis.variations.size)
        assertEquals(1, analysis.variations[0].multiPvIndex)
        assertEquals(EngineScore.Centipawns(35), analysis.primaryVariation?.score)
        assertEquals(2, analysis.variations[1].multiPvIndex)

        engine.shutdown()
        assertEquals(EngineLifecycleState.STOPPED, engine.lifecycleState.value)
        assertTrue(transport.sentCommands.contains("quit"))
    }

    @Test
    fun lowDifficultyMultiPvConfigsSearchWithoutThrowing() = runTest {
        val exe = createDummyExecutable()
        lateinit var transport: ScriptedTransport
        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = object : StockfishTransportFactory {
                override fun open(executablePath: String): StockfishTransport {
                    transport = ScriptedTransport { cmd, t ->
                        when {
                            cmd == "uci" -> t.emit(
                                "id name Fairy-Stockfish 141226",
                                "id author the Stockfish developers",
                                "option name Skill Level type spin default 20 min -20 max 20",
                                "option name MultiPV type spin default 1 min 1 max 500",
                                "uciok",
                            )
                            cmd == "isready" -> t.emit("readyok")
                            cmd.startsWith("go ") -> t.emit("bestmove e2e4")
                        }
                    }
                    return transport
                }
            },
        )

        val config = DifficultyLevel.LEVEL_1.engineConfig(maxThreads = 1)
        engine.initialize(config).getOrThrow()
        assertTrue(transport.sentCommands.contains("setoption name MultiPV value 10"))
        val result = engine.findBestMove(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            config = config,
        )
        assertTrue(result.isSuccess)
        engine.shutdown()
    }

    @Test
    fun initializeRestartsTheProcessWhenSwitchingBetweenOfficialAndFairyBinaries() = runTest {
        val official = tempFolder.newFile("libstockfish.so").apply {
            writeText("#!/bin/sh\nexit 0\n")
            assertTrue(setExecutable(true))
        }
        val fairy = tempFolder.newFile("libfairy_stockfish.so").apply {
            writeText("#!/bin/sh\nexit 0\n")
            assertTrue(setExecutable(true))
        }
        val openedPaths = mutableListOf<String>()
        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport {
                openedPaths += executablePath
                val isFairy = executablePath.endsWith("libfairy_stockfish.so")
                return ScriptedTransport { cmd, t ->
                    when (cmd) {
                        "uci" -> t.emit(
                            "id name ${if (isFairy) "Fairy-Stockfish 141226" else "Stockfish 17.1"}",
                            "id author the Stockfish developers",
                            if (isFairy) {
                                "option name Skill Level type spin default 20 min -20 max 20"
                            } else {
                                "option name Skill Level type spin default 20 min 0 max 20"
                            },
                            "option name UCI_Variant type combo default chess var chess",
                            "option name MultiPV type spin default 1 min 1 max 5",
                            "uciok",
                        )
                        "isready" -> t.emit("readyok")
                    }
                }
            }
        }
        val locator = object : StockfishBinaryLocator {
            override fun locateExecutable(config: EngineConfiguration): Result<File> =
                Result.success(if (config.requiresFairyStockfish) fairy else official)
        }
        val engine = ProcessStockfishEngine(binaryLocator = locator, transportFactory = factory)

        val officialInfo = engine.initialize(DifficultyLevel.LEVEL_4.engineConfig(1)).getOrThrow()
        val fairyInfo = engine.initialize(DifficultyLevel.LEVEL_1.engineConfig(1)).getOrThrow()
        val officialAgain = engine.initialize(DifficultyLevel.LEVEL_4.engineConfig(1)).getOrThrow()

        assertEquals("Stockfish 17.1", officialInfo.name)
        assertEquals("Fairy-Stockfish 141226", fairyInfo.name)
        assertEquals("Stockfish 17.1", officialAgain.name)
        assertEquals(
            listOf(official.absolutePath, fairy.absolutePath, official.absolutePath),
            openedPaths,
        )
    }

    @Test
    fun initializeReusesFairyFallbackForStandardConfigsWithoutRestarting() = runTest {
        val fairy = tempFolder.newFile("libfairy_stockfish.so").apply {
            writeText("#!/bin/sh\nexit 0\n")
            assertTrue(setExecutable(true))
        }
        val openedPaths = mutableListOf<String>()
        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport {
                openedPaths += executablePath
                return ScriptedTransport { cmd, t ->
                    when (cmd) {
                        "uci" -> t.emit(
                            "id name Fairy-Stockfish 141226",
                            "id author the Stockfish developers",
                            "option name Skill Level type spin default 20 min -20 max 20",
                            "option name MultiPV type spin default 1 min 1 max 10",
                            "uciok",
                        )
                        "isready" -> t.emit("readyok")
                    }
                }
            }
        }
        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(fairy),
            transportFactory = factory,
        )

        val fairyInfo = engine.initialize(DifficultyLevel.LEVEL_1.engineConfig(1)).getOrThrow()
        val standardInfo = engine.initialize(DifficultyLevel.LEVEL_4.engineConfig(1)).getOrThrow()

        assertEquals("Fairy-Stockfish 141226", fairyInfo.name)
        assertEquals("Fairy-Stockfish 141226", standardInfo.name)
        assertEquals(listOf(fairy.absolutePath), openedPaths)
    }

    @Test
    fun cancelSearchAndUnexpectedTerminationRecoverCleanly() = runTest {
        val exe = createDummyExecutable()
        val goStarted = CompletableDeferred<Unit>()
        var spawnCount = 0
        lateinit var currentTransport: ScriptedTransport

        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport {
                spawnCount += 1
                val index = spawnCount
                currentTransport = ScriptedTransport { cmd, t ->
                    when {
                        cmd == "uci" -> t.emit("id name Stockfish 17.1", "uciok")
                        cmd == "isready" -> t.emit("readyok")
                        cmd.startsWith("go ") -> {
                            if (index == 1) {
                                goStarted.complete(Unit)
                            } else {
                                t.emit("bestmove g1f3")
                            }
                        }
                        cmd == "stop" -> {
                            t.emit("bestmove e2e4")
                        }
                    }
                }
                return currentTransport
            }
        }

        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = factory,
        )

        engine.initialize(EngineConfiguration.CLUB).getOrThrow()

        // 1. Cancel search in-flight -> sends `stop` and returns SearchCancelled with engine back to READY
        val searchJob = async {
            engine.findBestMove(
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                config = EngineConfiguration.CLUB,
            )
        }
        goStarted.await()
        engine.cancelSearch().getOrThrow()
        val cancelledResult = searchJob.await()
        assertTrue(cancelledResult.isFailure)
        assertTrue(cancelledResult.exceptionOrNull() is StockfishError.SearchCancelled)
        assertEquals(EngineLifecycleState.READY, engine.lifecycleState.value)

        // 2. Sudden process termination mid-wait -> ProcessTerminated + FAILED, then re-initializes cleanly
        currentTransport.simulateCrash(139)
        val crashedResult = engine.analyzePosition(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            limits = EngineSearchLimits(depth = 5),
        )
        assertTrue(crashedResult.isFailure)
        assertTrue(crashedResult.exceptionOrNull() is StockfishError.ProcessTerminated)
        assertEquals(EngineLifecycleState.FAILED, engine.lifecycleState.value)

        // Recover with a fresh initialize()
        engine.initialize(EngineConfiguration.CLUB).getOrThrow()
        val recoveredMove = engine.findBestMove(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            config = EngineConfiguration.CLUB,
        ).getOrThrow()
        assertEquals("g1f3", recoveredMove.bestMoveUci)
    }

    @Test
    fun cancelSearchWhenStopIsIgnoredUnblocksAfterGraceTimeoutAndRecovers() = runBlocking {
        val exe = createDummyExecutable()
        val goStarted = CompletableDeferred<Unit>()
        val stopCount = AtomicInteger(0)
        var spawnCount = 0

        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport {
                spawnCount += 1
                val index = spawnCount
                return ScriptedTransport { cmd, t ->
                    when {
                        cmd == "uci" -> t.emit("id name Stockfish 17.1", "uciok")
                        cmd == "isready" -> t.emit("readyok")
                        cmd.startsWith("go ") -> {
                            if (index == 1) {
                                goStarted.complete(Unit)
                            } else {
                                t.emit("bestmove d2d4")
                            }
                        }
                        cmd == "stop" -> {
                            stopCount.incrementAndGet()
                            // Intentionally ignore stop: never emit bestmove
                        }
                    }
                }
            }
        }

        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = factory,
            stopGraceTimeoutMs = 100L,
        )

        engine.initialize(EngineConfiguration.CLUB).getOrThrow()
        val searchJob = async {
            engine.findBestMove(
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                config = EngineConfiguration.CLUB,
            )
        }
        goStarted.await()
        engine.cancelSearch().getOrThrow()
        engine.cancelSearch().getOrThrow()

        val cancelledResult = withTimeout(5_000L) { searchJob.await() }
        assertTrue(cancelledResult.isFailure)
        assertTrue(cancelledResult.exceptionOrNull() is StockfishError.SearchCancelled)
        assertEquals(1, stopCount.get())
        assertEquals(EngineLifecycleState.STOPPED, engine.lifecycleState.value)

        // Fresh initialize() spawns a clean transport after forced close
        engine.initialize(EngineConfiguration.CLUB).getOrThrow()
        val recovered = engine.findBestMove(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            config = EngineConfiguration.CLUB,
        ).getOrThrow()
        assertEquals("d2d4", recovered.bestMoveUci)
    }

    @Test
    fun coroutineCancellationSendsStopOnceOffCallerThreadAndDoesNotHang() = runBlocking {
        val exe = createDummyExecutable()
        val goStarted = CompletableDeferred<Unit>()
        val stopSentDeferred = CompletableDeferred<String>()
        val stopCount = AtomicInteger(0)

        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport =
                ScriptedTransport { cmd, t ->
                    when {
                        cmd == "uci" -> t.emit("id name Stockfish 17.1", "uciok")
                        cmd == "isready" -> t.emit("readyok")
                        cmd.startsWith("go ") -> goStarted.complete(Unit)
                        cmd == "stop" -> {
                            stopCount.incrementAndGet()
                            stopSentDeferred.complete(Thread.currentThread().name)
                            // Intentionally ignore stop to verify grace timeout unblocks
                        }
                    }
                }
        }

        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = factory,
            ioDispatcher = Dispatchers.IO,
            stopGraceTimeoutMs = 100L,
        )

        engine.initialize(EngineConfiguration.CLUB).getOrThrow()
        val callerThreadName = Thread.currentThread().name
        val searchJob = launch {
            engine.findBestMove(
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                config = EngineConfiguration.CLUB,
            )
        }
        goStarted.await()

        withTimeout(5_000L) {
            searchJob.cancelAndJoin()
        }
        val stopThreadName = withTimeout(5_000L) { stopSentDeferred.await() }

        assertEquals(1, stopCount.get())
        assertNotEquals(callerThreadName, stopThreadName)
    }

    @Test
    fun shutdownMidSearchWhenStopIsIgnoredDoesNotHang() = runBlocking {
        val exe = createDummyExecutable()
        val goStarted = CompletableDeferred<Unit>()

        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport =
                ScriptedTransport { cmd, t ->
                    when {
                        cmd == "uci" -> t.emit("id name Stockfish 17.1", "uciok")
                        cmd == "isready" -> t.emit("readyok")
                        cmd.startsWith("go ") -> goStarted.complete(Unit)
                        // Intentionally ignore stop
                    }
                }
        }

        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = factory,
            stopGraceTimeoutMs = 100L,
        )

        engine.initialize(EngineConfiguration.CLUB).getOrThrow()
        val searchJob = launch {
            engine.findBestMove(
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                config = EngineConfiguration.CLUB,
            )
        }
        goStarted.await()

        withTimeout(5_000L) {
            engine.shutdown()
            searchJob.join()
        }
        assertEquals(EngineLifecycleState.STOPPED, engine.lifecycleState.value)
    }

    @Test
    fun searchIgnoresMalformedInfoLinesAndRejectsMalformedBestMove() = runTest {
        val exe = createDummyExecutable()
        val searchIndex = AtomicInteger(0)

        val factory = object : StockfishTransportFactory {
            override fun open(executablePath: String): StockfishTransport =
                ScriptedTransport { cmd, t ->
                    when {
                        cmd == "uci" -> t.emit("id name Stockfish 17.1", "uciok")
                        cmd == "isready" -> t.emit("readyok")
                        cmd.startsWith("go ") -> {
                            if (searchIndex.incrementAndGet() == 1) {
                                t.emit(
                                    "info depth 12 multipv 0 score cp 99 pv e2e4",
                                    "info depth 12 multipv 3 score cp 50 pv d2d4",
                                    "info depth 12 multipv 1 score cp 20 pv not_a_move",
                                    "info depth 12 multipv 1 score cp 32 pv e2e4 e7e5",
                                    "bestmove e2e4 ponder e7e5",
                                )
                            } else {
                                t.emit("bestmove garbage_token")
                            }
                        }
                    }
                }
        }

        val engine = ProcessStockfishEngine(
            binaryLocator = ExplicitStockfishBinaryLocator(exe),
            transportFactory = factory,
        )
        engine.initialize(EngineConfiguration.CLUB).getOrThrow()

        val validAnalysis = engine.analyzePosition(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            limits = EngineSearchLimits(depth = 12, multiPv = 1),
        ).getOrThrow()
        assertEquals("e2e4", validAnalysis.bestMoveUci)
        assertEquals(1, validAnalysis.variations.size)
        assertEquals(EngineScore.Centipawns(32), validAnalysis.primaryVariation?.score)

        val malformedResult = engine.analyzePosition(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            limits = EngineSearchLimits(depth = 12, multiPv = 1),
        )
        assertTrue(malformedResult.isFailure)
        assertTrue(malformedResult.exceptionOrNull() is StockfishError.InvalidResponse)
    }
}
