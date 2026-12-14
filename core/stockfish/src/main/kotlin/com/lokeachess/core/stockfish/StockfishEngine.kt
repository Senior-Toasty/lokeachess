package com.lokeachess.core.stockfish

import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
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
        Log.d(TAG, "Starting Stockfish process: $executablePath")
        val process = try {
            ProcessBuilder(executablePath)
                .redirectErrorStream(true)
                .start()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start Stockfish process: $executablePath", t)
            throw t
        }
        val transport = OsProcessStockfishTransport(process)
        Log.d(TAG, "Stockfish process started: alive=${transport.isAlive}")
        return transport
    }

    private companion object {
        const val TAG = "StockfishEngine"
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
    private val handshakeTimeoutMs: Long = 30_000L,
    private val stopGraceTimeoutMs: Long = 1_500L,
) : StockfishEngine {

    private class ActiveSearchState(
        val transport: StockfishTransport,
        val cancelRequested: AtomicBoolean = AtomicBoolean(false),
        val timedOut: AtomicBoolean = AtomicBoolean(false),
        val stopSent: AtomicBoolean = AtomicBoolean(false),
        val bestMoveSeen: AtomicBoolean = AtomicBoolean(false),
        val finished: AtomicBoolean = AtomicBoolean(false),
        val graceJob: AtomicReference<Job?> = AtomicReference(null),
    )

    private val sessionMutex = Mutex()
    private val writeLock = Any()
    private val activeTransport = AtomicReference<StockfishTransport?>(null)
    private val activeSearch = AtomicReference<ActiveSearchState?>(null)
    private val stopScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val isSearching = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

    private var activeInfo: EngineInfo? = null
    private var appliedConfig: EngineConfiguration? = null

    private val _lifecycleState = MutableStateFlow(EngineLifecycleState.STOPPED)
    override val lifecycleState: StateFlow<EngineLifecycleState> = _lifecycleState.asStateFlow()

    override suspend fun initialize(config: EngineConfiguration): Result<EngineInfo> =
        withContext(ioDispatcher) {
            sessionMutex.withLock {
                val binaryFile = binaryLocator.locateExecutable(config).getOrElse { err ->
                    _lifecycleState.value = EngineLifecycleState.FAILED
                    return@withLock Result.failure(err)
                }

                val existing = activeTransport.get()
                val existingInfo = activeInfo
                if (existing != null && existing.isAlive && existingInfo != null &&
                    _lifecycleState.value == EngineLifecycleState.READY
                ) {
                    if (existingInfo.binaryPath != binaryFile.absolutePath) {
                        resetClosedTransportLocked()
                    } else {
                        val reconfigResult = runCatching {
                            applyConfigIfNeededLocked(existing, config)
                        }
                        if (reconfigResult.isSuccess) {
                            return@withLock Result.success(existingInfo)
                        }
                        resetClosedTransportLocked()
                    }
                }

                closeTransportLocked(sendQuit = false)
                _lifecycleState.value = EngineLifecycleState.INITIALIZING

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
                    validateFairyRequirement(config, info)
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
                    validateFairyRequirement(config, activeInfo)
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
            val limits = try {
                config.toSearchLimits(
                    whiteTimeMs = clockWhiteMs,
                    blackTimeMs = clockBlackMs,
                    whiteIncrementMs = clockWhiteIncMs,
                    blackIncrementMs = clockBlackIncMs,
                )
            } catch (t: Throwable) {
                return@withLock Result.failure(
                    StockfishError.InvalidResponse(
                        t.message ?: "Invalid engine search configuration",
                    ),
                )
            }
            executeSearchLocked(transport, fen, movesUci, limits)
        }
    }

    override suspend fun cancelSearch(): Result<Unit> = withContext(ioDispatcher) {
        val search = activeSearch.get() ?: return@withContext Result.success(Unit)
        if (search.finished.get() || !isSearching.get()) {
            return@withContext Result.success(Unit)
        }
        cancelRequested.set(true)
        search.cancelRequested.set(true)
        val sendFailure = sendStopOnce(search)
        scheduleStopGraceClose(search)
        if (sendFailure != null) {
            Result.failure(toStockfishError(sendFailure))
        } else {
            Result.success(Unit)
        }
    }

    override suspend fun shutdown() {
        withContext(NonCancellable + ioDispatcher) {
            activeSearch.get()?.let { search ->
                cancelRequested.set(true)
                search.cancelRequested.set(true)
                sendStopOnce(search)
                scheduleStopGraceClose(search)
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

    @OptIn(InternalCoroutinesApi::class)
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

        val searchState = ActiveSearchState(transport = transport)
        activeSearch.set(searchState)
        cancelRequested.set(false)
        isSearching.set(true)
        _lifecycleState.value = EngineLifecycleState.SEARCHING

        // The blocking read cannot complete when the job is cancelled, so the
        // stop/close handler must run as soon as cancellation starts.
        val cancelHook = currentCoroutineContext()[Job]?.invokeOnCompletion(
            onCancelling = true,
        ) { cause ->
            if (cause is CancellationException) {
                cancelRequested.set(true)
                searchState.cancelRequested.set(true)
                stopScope.launch {
                    sendStopOnce(searchState)
                    scheduleStopGraceClose(searchState)
                }
            }
        }

        try {
            sendCommandLocked(transport, positionCmd)
            sendCommandLocked(transport, UciProtocolCodec.formatGo(limits))

            val bestMove = withBlockingReadWatchdog(
                timeoutMs = searchBudgetMs,
                onTimeout = {
                    searchState.timedOut.set(true)
                    sendStopOnce(searchState)
                    delay(stopGraceTimeoutMs)
                    if (!searchState.finished.get()) {
                        runCatching { transport.close() }
                    }
                },
            ) {
                while (true) {
                    val line = readLineOrFail(transport)
                    when (val msg = UciProtocolCodec.parseLine(line)) {
                        is UciMessage.InfoPv -> {
                            if (msg.pv.multiPvIndex in 1..limits.multiPv) {
                                pvByIndex[msg.pv.multiPvIndex] = msg.pv
                            }
                        }
                        is UciMessage.BestMove -> {
                            searchState.bestMoveSeen.set(true)
                            return@withBlockingReadWatchdog msg
                        }
                        else -> Unit
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }

            if (searchState.timedOut.get() || bestMove == null) {
                withContext(NonCancellable) {
                    if (bestMove == null) {
                        drainOrResetAfterStopLocked(searchState)
                    } else if (transport.isAlive) {
                        _lifecycleState.value = EngineLifecycleState.READY
                    }
                }
                return Result.failure(
                    StockfishError.SearchTimedOut("Stockfish search exceeded ${searchBudgetMs}ms"),
                )
            }

            if (searchState.cancelRequested.get() || cancelRequested.get()) {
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
                searchState.cancelRequested.set(true)
                drainOrResetAfterStopLocked(searchState)
            }
            throw ce
        } catch (t: Throwable) {
            if (searchState.timedOut.get()) {
                resetClosedTransportLocked()
                return Result.failure(
                    StockfishError.SearchTimedOut("Stockfish search exceeded ${searchBudgetMs}ms"),
                )
            }
            if (searchState.cancelRequested.get()) {
                resetClosedTransportLocked()
                if (currentCoroutineContext()[Job]?.isCancelled == true) {
                    throw CancellationException("Stockfish search was cancelled", t)
                }
                return Result.failure(StockfishError.SearchCancelled())
            }
            handleTransportFailureLocked(t)
            return Result.failure(toStockfishError(t))
        } finally {
            searchState.finished.set(true)
            searchState.graceJob.getAndSet(null)?.cancel()
            activeSearch.compareAndSet(searchState, null)
            cancelHook?.dispose()
            isSearching.set(false)
            cancelRequested.set(false)
            if (_lifecycleState.value == EngineLifecycleState.SEARCHING) {
                val alive = activeTransport.get()?.isAlive == true
                _lifecycleState.value = if (alive) EngineLifecycleState.READY else EngineLifecycleState.FAILED
            }
        }
    }

    private fun validateFairyRequirement(
        config: EngineConfiguration,
        info: EngineInfo?,
    ) {
        if (!config.requiresFairyStockfish) return
        if (info?.isFairyStockfish == true) return
        throw StockfishError.UnsupportedConfiguration(
            "Difficulty/variant configuration requires Fairy-Stockfish " +
                "(skillLevel=${config.skillLevel}, uciVariant=${config.uciVariant}); " +
                "the bundled engine reports '${info?.name ?: "unknown"}'.",
        )
    }

    private suspend fun applyConfigIfNeededLocked(
        transport: StockfishTransport,
        config: EngineConfiguration,
        force: Boolean = false,
    ) {
        if (!force && appliedConfig == config) return
        val fairyEngine = activeInfo?.isFairyStockfish == true
        for (cmd in UciProtocolCodec.formatOptions(config, includeVariantOption = fairyEngine)) {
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

    private fun sendStopOnce(search: ActiveSearchState): Throwable? {
        if (search.finished.get()) return null
        if (!search.stopSent.compareAndSet(false, true)) return null
        return runCatching { sendCommandLocked(search.transport, "stop") }.exceptionOrNull()
    }

    private fun scheduleStopGraceClose(search: ActiveSearchState) {
        if (search.finished.get()) return
        val job = stopScope.launch(Dispatchers.Default) {
            delay(stopGraceTimeoutMs)
            if (!search.finished.get()) {
                runCatching { search.transport.close() }
            }
        }
        if (!search.graceJob.compareAndSet(null, job)) {
            job.cancel()
        } else if (search.finished.get()) {
            search.graceJob.getAndSet(null)?.cancel()
        }
    }

    private fun resetClosedTransportLocked() {
        closeTransportLocked(sendQuit = false)
        activeInfo = null
        appliedConfig = null
        _lifecycleState.value = EngineLifecycleState.STOPPED
    }

    private suspend fun drainOrResetAfterStopLocked(searchState: ActiveSearchState) {
        val transport = searchState.transport
        if (searchState.bestMoveSeen.get()) {
            if (transport.isAlive) {
                _lifecycleState.value = EngineLifecycleState.READY
            } else {
                resetClosedTransportLocked()
            }
            return
        }
        if (!transport.isAlive) {
            resetClosedTransportLocked()
            return
        }

        sendStopOnce(searchState)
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
                        searchState.bestMoveSeen.set(true)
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
            resetClosedTransportLocked()
        }
    }

    private suspend fun <T> withBlockingReadWatchdog(
        timeoutMs: Long,
        onTimeout: suspend () -> Unit,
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
            return (explicitMoveMs + 30_000L).coerceAtLeast(30_000L)
        }
        val maxClockMs = listOfNotNull(limits.whiteTimeMs, limits.blackTimeMs).maxOrNull()
        if (maxClockMs != null) {
            return (maxClockMs + 30_000L).coerceAtLeast(30_000L)
        }
        return 120_000L
    }
}
