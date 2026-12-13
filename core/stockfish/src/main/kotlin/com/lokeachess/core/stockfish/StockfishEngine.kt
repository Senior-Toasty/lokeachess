package com.lokeachess.core.stockfish

import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Asynchronous UCI chess engine contract for computer opponent play and position evaluation.
 * All operations execute off the Android main thread and serialize engine access cleanly.
 */
interface StockfishEngine {
    val lifecycleState: StateFlow<EngineLifecycleState>

    suspend fun initialize(
        config: EngineConfiguration = EngineConfiguration.CLUB,
    ): Result<EngineInfo>

    suspend fun configure(config: EngineConfiguration): Result<Unit>

    suspend fun newGame(): Result<Unit>

    suspend fun analyzePosition(
        fen: String,
        movesUci: List<String> = emptyList(),
        limits: EngineSearchLimits,
    ): Result<EngineSearchResult>

    suspend fun findBestMove(
        fen: String,
        movesUci: List<String> = emptyList(),
        config: EngineConfiguration = EngineConfiguration.CLUB,
        clockWhiteMs: Long? = null,
        clockBlackMs: Long? = null,
        clockWhiteIncMs: Long? = null,
        clockBlackIncMs: Long? = null,
    ): Result<EngineSearchResult>

    suspend fun cancelSearch(): Result<Unit>

    suspend fun shutdown()
}

interface StockfishTransport : Closeable {
    val isAlive: Boolean
    fun sendLine(line: String)
    fun readLine(): String?
    fun exitCodeOrNull(): Int?
}

interface StockfishTransportFactory {
    fun open(executablePath: String): StockfishTransport
}

class ProcessBuilderStockfishTransportFactory : StockfishTransportFactory {
    override fun open(executablePath: String): StockfishTransport {
        val process = ProcessBuilder(executablePath)
            .redirectErrorStream(true)
            .start()
        return OsProcessStockfishTransport(process)
    }
}

private class OsProcessStockfishTransport(
    private val process: Process,
) : StockfishTransport {
    private val writer = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.UTF_8))
    private val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))

    override val isAlive: Boolean
        get() = try {
            process.exitValue()
            false
        } catch (_: IllegalThreadStateException) {
            true
        }

    override fun sendLine(line: String) {
        writer.write(line)
        writer.newLine()
        writer.flush()
    }

    override fun readLine(): String? = reader.readLine()

    override fun exitCodeOrNull(): Int? = try {
        process.exitValue()
    } catch (_: IllegalThreadStateException) {
        null
    }

    override fun close() {
        runCatching { writer.close() }
        runCatching { reader.close() }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                process.destroyForcibly()
            } else {
                process.destroy()
            }
        }
    }
}

class ProcessStockfishEngine(
    private val binaryLocator: StockfishBinaryLocator,
    private val transportFactory: StockfishTransportFactory = ProcessBuilderStockfishTransportFactory(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val handshakeTimeoutMs: Long = 5_000L,
    private val stopGraceTimeoutMs: Long = 1_500L,
) : StockfishEngine {

    private val sessionMutex = Mutex()
    private val writeLock = Any()
    private val activeTransport = AtomicReference<StockfishTransport?>(null)
    private val isSearching = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

    private var activeInfo: EngineInfo? = null
    private var appliedConfig: EngineConfiguration? = null

    private val _lifecycleState = MutableStateFlow(EngineLifecycleState.STOPPED)
    override val lifecycleState: StateFlow<EngineLifecycleState> = _lifecycleState.asStateFlow()

    override suspend fun initialize(config: EngineConfiguration): Result<EngineInfo> =
        withContext(ioDispatcher) {
            sessionMutex.withLock {
                val existing = activeTransport.get()
                val existingInfo = activeInfo
                if (existing != null && existing.isAlive && existingInfo != null &&
                    _lifecycleState.value == EngineLifecycleState.READY
                ) {
                    applyConfigIfNeededLocked(existing, config)
                    return@withLock Result.success(existingInfo)
                }

                closeTransportLocked(sendQuit = false)
                _lifecycleState.value = EngineLifecycleState.INITIALIZING

                val binaryFile = binaryLocator.locateExecutable().getOrElse { err ->
                    _lifecycleState.value = EngineLifecycleState.FAILED
                    return@withLock Result.failure(err)
                }

                val transport = try {
                    transportFactory.open(binaryFile.absolutePath)
                } catch (t: Throwable) {
                    _lifecycleState.value = EngineLifecycleState.FAILED
                    return@withLock Result.failure(
                        StockfishError.InitializationFailed(
                            "Failed to spawn Stockfish process at ${binaryFile.absolutePath}: ${t.message}",
                            t,
                        ),
                    )
                }

                activeTransport.set(transport)

                val initResult = runCatching {
                    sendCommandLocked(transport, "uci")
                    var engineName = "Stockfish"
                    var engineAuthor = "The Stockfish developers"
                    val supportedOptions = linkedSetOf<String>()

                    val handshakeTimedOut = AtomicBoolean(false)
                    val uciOk = try {
                        withBlockingReadWatchdog(
                            timeoutMs = handshakeTimeoutMs,
                            onTimeout = {
                                handshakeTimedOut.set(true)
                                runCatching { transport.close() }
                            },
                        ) {
                            while (true) {
                                val line = readLineOrFail(transport)
                                when (val msg = UciProtocolCodec.parseLine(line)) {
                                    is UciMessage.Id -> when (msg.field) {
                                        "name" -> engineName = msg.value
                                        "author" -> engineAuthor = msg.value
                                    }
                                    is UciMessage.Option -> supportedOptions += msg.name
                                    is UciMessage.UciOk -> return@withBlockingReadWatchdog true
                                    else -> Unit
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            false
                        }
                    } catch (err: Throwable) {
                        if (handshakeTimedOut.get()) {
                            throw StockfishError.InitializationFailed(
                                "Timed out waiting for 'uciok' from Stockfish after ${handshakeTimeoutMs}ms",
                                err,
                            )
                        }
                        throw err
                    }

                    if (!uciOk || handshakeTimedOut.get()) {
                        throw StockfishError.InitializationFailed(
                            "Timed out waiting for 'uciok' from Stockfish after ${handshakeTimeoutMs}ms",
                        )
                    }

                    val info = EngineInfo(
                        name = engineName,
                        author = engineAuthor,
                        supportedOptions = supportedOptions,
                        binaryPath = binaryFile.absolutePath,
                    )
                    applyConfigIfNeededLocked(transport, config, force = true)
                    activeInfo = info
                    _lifecycleState.value = EngineLifecycleState.READY
                    info
                }

                if (initResult.isFailure) {
                    closeTransportLocked(sendQuit = false)
                    _lifecycleState.value = EngineLifecycleState.FAILED
                    val cause = initResult.exceptionOrNull()!!
                    val mapped = if (cause is StockfishError) {
                        cause
                    } else {
                        StockfishError.InitializationFailed(
                            cause.message ?: "Stockfish initialization failed",
                            cause,
                        )
                    }
                    return@withLock Result.failure(mapped)
                }

                Result.success(initResult.getOrThrow())
            }
        }

    override suspend fun configure(config: EngineConfiguration): Result<Unit> =
        withContext(ioDispatcher) {
            sessionMutex.withLock {
                val transport = activeTransport.get()
                if (transport == null || !transport.isAlive) {
                    return@withLock Result.failure(StockfishError.NotInitialized())
                }
                runCatching {
                    applyConfigIfNeededLocked(transport, config, force = true)
                }.fold(
                    onSuccess = { Result.success(Unit) },
                    onFailure = { err ->
                        handleTransportFailureLocked(err)
                        Result.failure(toStockfishError(err))
                    },
                )
            }
        }

    override suspend fun newGame(): Result<Unit> = withContext(ioDispatcher) {
        sessionMutex.withLock {
            val transport = activeTransport.get()
            if (transport == null || !transport.isAlive) {
                return@withLock Result.failure(StockfishError.NotInitialized())
            }
            runCatching {
                sendCommandLocked(transport, "ucinewgame")
                awaitReadyOkLocked(transport)
            }.fold(
                onSuccess = { Result.success(Unit) },
                onFailure = { err ->
                    handleTransportFailureLocked(err)
                    Result.failure(toStockfishError(err))
                },
            )
        }
    }

    override suspend fun analyzePosition(
        fen: String,
        movesUci: List<String>,
        limits: EngineSearchLimits,
    ): Result<EngineSearchResult> = withContext(ioDispatcher) {
        sessionMutex.withLock {
            val transport = activeTransport.get()
            if (transport == null || !transport.isAlive) {
                return@withLock Result.failure(StockfishError.NotInitialized())
            }
            executeSearchLocked(transport, fen, movesUci, limits)
        }
    }

    override suspend fun findBestMove(
        fen: String,
        movesUci: List<String>,
        config: EngineConfiguration,
        clockWhiteMs: Long?,
        clockBlackMs: Long?,
        clockWhiteIncMs: Long?,
        clockBlackIncMs: Long?,
    ): Result<EngineSearchResult> = withContext(ioDispatcher) {
        sessionMutex.withLock {
            val transport = activeTransport.get()
            if (transport == null || !transport.isAlive) {
                return@withLock Result.failure(StockfishError.NotInitialized())
            }
            try {
                applyConfigIfNeededLocked(transport, config)
            } catch (t: Throwable) {
                handleTransportFailureLocked(t)
                return@withLock Result.failure(toStockfishError(t))
            }
            val limits = config.toSearchLimits(
                whiteTimeMs = clockWhiteMs,
                blackTimeMs = clockBlackMs,
                whiteIncrementMs = clockWhiteIncMs,
                blackIncrementMs = clockBlackIncMs,
            )
            executeSearchLocked(transport, fen, movesUci, limits)
        }
    }

    override suspend fun cancelSearch(): Result<Unit> = withContext(ioDispatcher) {
        val transport = activeTransport.get() ?: return@withContext Result.success(Unit)
        if (!isSearching.get()) {
            return@withContext Result.success(Unit)
        }
        cancelRequested.set(true)
        try {
            sendCommandLocked(transport, "stop")
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(toStockfishError(t))
        }
    }

    override suspend fun shutdown() {
        withContext(NonCancellable + ioDispatcher) {
            if (isSearching.get()) {
                cancelRequested.set(true)
                activeTransport.get()?.let { transport ->
                    runCatching { sendCommandLocked(transport, "stop") }
                }
            }
            sessionMutex.withLock {
                closeTransportLocked(sendQuit = true)
                activeInfo = null
                appliedConfig = null
                isSearching.set(false)
                cancelRequested.set(false)
                _lifecycleState.value = EngineLifecycleState.STOPPED
            }
        }
    }

    private suspend fun executeSearchLocked(
        transport: StockfishTransport,
        fen: String,
        movesUci: List<String>,
        limits: EngineSearchLimits,
    ): Result<EngineSearchResult> {
        val positionCmd = try {
            UciProtocolCodec.formatPosition(fen, movesUci)
        } catch (arg: IllegalArgumentException) {
            return Result.failure(
                StockfishError.InvalidResponse(arg.message ?: "Invalid FEN/move input"),
            )
        }

        val currentCfg = appliedConfig
        if (currentCfg != null && currentCfg.multiPv != limits.multiPv) {
            try {
                sendCommandLocked(
                    transport,
                    UciProtocolCodec.formatSetOption("MultiPV", limits.multiPv.toString()),
                )
                awaitReadyOkLocked(transport)
                appliedConfig = currentCfg.copy(multiPv = limits.multiPv)
            } catch (t: Throwable) {
                handleTransportFailureLocked(t)
                return Result.failure(toStockfishError(t))
            }
        }

        val searchBudgetMs = computeReadTimeoutMs(limits)
        val pvByIndex = linkedMapOf<Int, PrincipalVariation>()

        cancelRequested.set(false)
        isSearching.set(true)
        _lifecycleState.value = EngineLifecycleState.SEARCHING

        val searchTimedOut = AtomicBoolean(false)
        val cancelHook = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                cancelRequested.set(true)
                runCatching { sendCommandLocked(transport, "stop") }
            }
        }

        try {
            sendCommandLocked(transport, positionCmd)
            sendCommandLocked(transport, UciProtocolCodec.formatGo(limits))

            val bestMove = withBlockingReadWatchdog(
                timeoutMs = searchBudgetMs,
                onTimeout = {
                    searchTimedOut.set(true)
                    runCatching { sendCommandLocked(transport, "stop") }
                },
            ) {
                while (true) {
                    val line = readLineOrFail(transport)
                    when (val msg = UciProtocolCodec.parseLine(line)) {
                        is UciMessage.InfoPv -> {
                            pvByIndex[msg.pv.multiPvIndex] = msg.pv
                        }
                        is UciMessage.BestMove -> {
                            return@withBlockingReadWatchdog msg
                        }
                        else -> Unit
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }

            if (searchTimedOut.get() || bestMove == null) {
                withContext(NonCancellable) {
                    if (bestMove == null) {
                        drainOrResetAfterStopLocked(transport)
                    } else if (transport.isAlive) {
                        _lifecycleState.value = EngineLifecycleState.READY
                    }
                }
                return Result.failure(
                    StockfishError.SearchTimedOut("Stockfish search exceeded ${searchBudgetMs}ms"),
                )
            }

            if (cancelRequested.get()) {
                _lifecycleState.value = EngineLifecycleState.READY
                return Result.failure(StockfishError.SearchCancelled())
            }

            if (bestMove.bestMoveUci == "(none)" || bestMove.bestMoveUci.isBlank()) {
                _lifecycleState.value = EngineLifecycleState.READY
                return Result.failure(
                    StockfishError.InvalidResponse(
                        "Engine returned no legal move ('${bestMove.rawLine}')",
                    ),
                )
            }

            val orderedVariations = pvByIndex.entries
                .sortedBy { it.key }
                .map { it.value }

            _lifecycleState.value = EngineLifecycleState.READY
            return Result.success(
                EngineSearchResult(
                    bestMoveUci = bestMove.bestMoveUci,
                    ponderMoveUci = bestMove.ponderMoveUci?.takeUnless { it == "(none)" },
                    variations = orderedVariations,
                    rawBestMoveLine = bestMove.rawLine,
                ),
            )
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                cancelRequested.set(true)
                drainOrResetAfterStopLocked(transport)
            }
            throw ce
        } catch (t: Throwable) {
            handleTransportFailureLocked(t)
            return Result.failure(toStockfishError(t))
        } finally {
            cancelHook?.dispose()
            isSearching.set(false)
            cancelRequested.set(false)
            if (_lifecycleState.value == EngineLifecycleState.SEARCHING) {
                val alive = activeTransport.get()?.isAlive == true
                _lifecycleState.value = if (alive) EngineLifecycleState.READY else EngineLifecycleState.FAILED
            }
        }
    }

    private suspend fun applyConfigIfNeededLocked(
        transport: StockfishTransport,
        config: EngineConfiguration,
        force: Boolean = false,
    ) {
        if (!force && appliedConfig == config) return
        for (cmd in UciProtocolCodec.formatOptions(config)) {
            sendCommandLocked(transport, cmd)
        }
        awaitReadyOkLocked(transport)
        appliedConfig = config
    }

    private suspend fun awaitReadyOkLocked(transport: StockfishTransport) {
        sendCommandLocked(transport, "isready")
        val readyTimedOut = AtomicBoolean(false)
        val ok = try {
            withBlockingReadWatchdog(
                timeoutMs = handshakeTimeoutMs,
                onTimeout = {
                    readyTimedOut.set(true)
                    runCatching { transport.close() }
                },
            ) {
                while (true) {
                    val line = readLineOrFail(transport)
                    if (UciProtocolCodec.parseLine(line) is UciMessage.ReadyOk) {
                        return@withBlockingReadWatchdog true
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
        } catch (err: Throwable) {
            if (readyTimedOut.get()) {
                throw StockfishError.CommunicationError(
                    "Timed out waiting for 'readyok' from Stockfish",
                    err,
                )
            }
            throw err
        }
        if (!ok || readyTimedOut.get()) {
            throw StockfishError.CommunicationError("Stockfish failed readiness check")
        }
    }

    private suspend fun drainOrResetAfterStopLocked(transport: StockfishTransport) {
        runCatching { sendCommandLocked(transport, "stop") }
        val drainTimedOut = AtomicBoolean(false)
        val drained = runCatching {
            withBlockingReadWatchdog(
                timeoutMs = stopGraceTimeoutMs,
                onTimeout = {
                    drainTimedOut.set(true)
                    runCatching { transport.close() }
                },
            ) {
                while (true) {
                    val line = transport.readLine() ?: return@withBlockingReadWatchdog false
                    if (UciProtocolCodec.parseLine(line) is UciMessage.BestMove) {
                        return@withBlockingReadWatchdog true
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
        }.getOrDefault(false)

        if (!drainTimedOut.get() && drained && transport.isAlive) {
            _lifecycleState.value = EngineLifecycleState.READY
        } else {
            closeTransportLocked(sendQuit = false)
            activeInfo = null
            appliedConfig = null
            _lifecycleState.value = EngineLifecycleState.STOPPED
        }
    }

    private suspend fun <T> withBlockingReadWatchdog(
        timeoutMs: Long,
        onTimeout: () -> Unit,
        block: suspend CoroutineScope.() -> T,
    ): T = coroutineScope {
        val watchdog = launch(Dispatchers.Default) {
            delay(timeoutMs)
            onTimeout()
        }
        try {
            block()
        } finally {
            watchdog.cancel()
        }
    }

    private fun sendCommandLocked(transport: StockfishTransport, command: String) {
        try {
            synchronized(writeLock) {
                transport.sendLine(command)
            }
        } catch (io: IOException) {
            throw StockfishError.ProcessTerminated(
                "Failed writing '$command' to Stockfish process: ${io.message}",
                io,
            )
        }
    }

    private fun readLineOrFail(transport: StockfishTransport): String {
        val line = try {
            transport.readLine()
        } catch (io: IOException) {
            throw StockfishError.ProcessTerminated(
                "Error reading from Stockfish process: ${io.message}",
                io,
            )
        }
        if (line == null) {
            val code = transport.exitCodeOrNull()
            throw StockfishError.ProcessTerminated(
                "Stockfish process terminated unexpectedly" +
                    (code?.let { " (exit code $it)" } ?: ""),
            )
        }
        return line
    }

    private fun closeTransportLocked(sendQuit: Boolean) {
        val current = activeTransport.getAndSet(null) ?: return
        if (sendQuit && current.isAlive) {
            runCatching { sendCommandLocked(current, "quit") }
        }
        runCatching { current.close() }
    }

    private fun handleTransportFailureLocked(err: Throwable) {
        if (err is StockfishError.ProcessTerminated || activeTransport.get()?.isAlive == false) {
            closeTransportLocked(sendQuit = false)
            activeInfo = null
            appliedConfig = null
            _lifecycleState.value = EngineLifecycleState.FAILED
        } else {
            val alive = activeTransport.get()?.isAlive == true
            _lifecycleState.value = if (alive) EngineLifecycleState.READY else EngineLifecycleState.FAILED
        }
    }

    private fun toStockfishError(err: Throwable): StockfishError =
        err as? StockfishError ?: StockfishError.CommunicationError(
            err.message ?: "Unexpected Stockfish communication error",
            err,
        )

    private fun computeReadTimeoutMs(limits: EngineSearchLimits): Long {
        val explicitMoveMs = limits.moveTimeMs
        if (explicitMoveMs != null) {
            return (explicitMoveMs + 10_000L).coerceAtLeast(15_000L)
        }
        val maxClockMs = listOfNotNull(limits.whiteTimeMs, limits.blackTimeMs).maxOrNull()
        if (maxClockMs != null) {
            return (maxClockMs + 15_000L).coerceAtLeast(15_000L)
        }
        return 120_000L
    }
}
