package com.lokeachess.app.ui.screens.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.audio.ChessSound
import com.lokeachess.app.audio.ChessSoundPlayer
import com.lokeachess.app.audio.ChessSoundRules
import com.lokeachess.app.data.ClockDisplayKey
import com.lokeachess.app.data.PlayMode
import com.lokeachess.app.data.PlaySession
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.ui.components.BoardGeometry
import com.lokeachess.app.ui.components.PendingPromotion
import com.lokeachess.core.chess.catalog.OpeningRecognitionController
import com.lokeachess.core.chess.catalog.OpeningRecognizer
import com.lokeachess.core.chess.catalog.RecognizedOpening
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.game.BoardOrientationMode
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.Premove
import com.lokeachess.core.chess.game.PremoveRules
import com.lokeachess.core.chess.game.PremoveAvailability
import com.lokeachess.core.chess.game.PremoveMode
import com.lokeachess.core.chess.game.PremoveQueue
import com.lokeachess.core.chess.game.PremoveResolution
import com.lokeachess.core.chess.game.PremoveTarget
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.LegalMoveModel
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.StockfishError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.LinkedHashMap

data class GameUiState(
    val game: ChessGameState? = null,
    val clock: ClockSnapshot? = null,
    val session: PlaySession = PlaySession(),
    val selectedSquare: String? = null,
    val selectedPocketRole: ChessPieceRole? = null,
    val legalDestinations: Set<String> = emptySet(),
    val pendingPromotion: PendingPromotion? = null,
    val premoves: PremoveQueue = PremoveQueue(),
    val premoveMode: PremoveMode = PremoveMode.ONE,
    val premoveTargets: List<PremoveTarget> = emptyList(),
    val isComputerThinking: Boolean = false,
    val errorMessage: String? = null,
    val duckHint: String? = null,
    val practiceFeedback: String? = null,
    val hintMove: Pair<String, String>? = null,
    val pgnDialogText: String? = null,
    val showImportDialog: Boolean = false,
    val importErrorMessage: String? = null,
    /** The named opening the current position belongs to; null before the book starts. */
    val opening: RecognizedOpening? = null,
    val flipped: Boolean = false,
    val orientationMode: BoardOrientationMode = BoardOrientationMode.AUTO_TURN,
    val manualOrientation: ChessSide = ChessSide.WHITE,
    val isLoading: Boolean = true,
) {
    val isComputerGame: Boolean get() = session.mode == PlayMode.VS_COMPUTER

    val playerSide: ChessSide get() = session.playerSide

    val bottomSide: ChessSide
        get() = resolveBottomSide(
            orientationMode = orientationMode,
            isComputerGame = isComputerGame,
            playerSide = playerSide,
            flipped = flipped,
        )

    val isPlayerTurn: Boolean
        get() = game?.position?.turn == playerSide

    val canInteract: Boolean
        get() = game?.status == GameStatus.ONGOING && (!isComputerGame || isPlayerTurn) && !isComputerThinking

    val premoveAvailability: PremoveAvailability
        get() = PremoveRules.availability(
            mode = premoveMode,
            isComputerGame = isComputerGame,
            gameOngoing = game?.status == GameStatus.ONGOING,
            isPlayerTurn = isPlayerTurn,
            variant = game?.variant ?: ChessVariant.STANDARD,
        )

    val canPremove: Boolean get() = premoveAvailability == PremoveAvailability.AVAILABLE

    /** Squares the queued premoves start from, drawn in the light premove red. */
    val premoveOriginSquares: Set<String> get() = premoves.origins

    /** Destination square to its order in the queue, drawn in the solid premove red. */
    val premoveDestinationSquares: Map<String, Int> get() = premoves.destinations

    val canTakeback: Boolean
        get() = !isComputerGame || session.casual

    val canHint: Boolean
        get() = isComputerGame && session.casual && game?.status == GameStatus.ONGOING &&
            isPlayerTurn && !isComputerThinking
}

/**
 * What the core's answer for a premove origin depends on. Two equal keys always produce the same
 * target squares, so a hit needs no FFI call.
 */
private data class PremoveTargetQuery(
    val gameId: String,
    val ply: Int,
    val variant: ChessVariant,
    val fen: String,
    val fromSquare: String,
    val assumed: List<Premove>,
)

private const val PREMOVE_TARGET_CACHE_SIZE = 16

class GameViewModel(
    private val engine: ChessGameEngine,
    private val sessionRepository: PlaySessionRepository,
    private val preferences: ThemePreferencesRepository,
    private val openingRecognizer: OpeningRecognizer,
    private val soundPlayer: ChessSoundPlayer? = null,
) : ViewModel() {

    /**
     * Recognition follows the game, not the screen: one controller for both game modes and for
     * replayed, undone and restored games, because they all arrive through `engine.activeGame`.
     */
    private val openingController = OpeningRecognitionController(
        recognizer = openingRecognizer,
        scope = viewModelScope,
        onResult = { opening -> _state.update { it.copy(opening = opening) } },
    )

    private var hasSeenFirstGameEmission = false
    private var computerMoveInFlight = false
    private var premoveQueryId = 0
    private var premoveQueryJob: Job? = null

    /**
     * Answers from the core for a (position, square, queue) the player already asked about. While
     * the opponent thinks the position does not change, so re-selecting a piece, or tapping a
     * piece again after a cancel, costs no FFI round trip. Touched from the main thread only.
     */
    private val premoveTargetCache =
        object : LinkedHashMap<PremoveTargetQuery, List<PremoveTarget>>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<PremoveTargetQuery, List<PremoveTarget>>,
            ): Boolean = size > PREMOVE_TARGET_CACHE_SIZE
        }

    private suspend fun <T> safeEngineCall(block: suspend () -> Result<T>): Result<T> =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Result.failure(t)
        }

    private val _state = MutableStateFlow(GameUiState())
    val state: StateFlow<GameUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            engine.activeGame.collect { game ->
                val previous = _state.value.game
                val gameChanged = game?.gameId != previous?.gameId
                val plyChanged = game?.currentPly != previous?.currentPly
                _state.update { current ->
                    val resetSelection = gameChanged || plyChanged
                    val gameEnded = game == null || game.status != GameStatus.ONGOING
                    val premoveAllowed = !gameEnded &&
                        current.isComputerGame &&
                        current.premoveMode != PremoveMode.OFF &&
                        game?.variant != ChessVariant.DUCK_CHESS
                    val duckTargets = if (game?.status == GameStatus.ONGOING &&
                        game.position.duckPlacementRequired
                    ) {
                        engine.legalDuckMoves().map { it.toSquare }.toSet()
                    } else {
                        emptySet()
                    }
                    current.copy(
                        game = game,
                        isLoading = false,
                        selectedSquare = if (resetSelection) null else current.selectedSquare,
                        selectedPocketRole = if (resetSelection) null else current.selectedPocketRole,
                        legalDestinations = when {
                            duckTargets.isNotEmpty() -> duckTargets
                            resetSelection -> emptySet()
                            else -> current.legalDestinations
                        },
                        premoves = when {
                            gameChanged || gameEnded || !premoveAllowed -> PremoveQueue()
                            else -> current.premoves
                        },
                        premoveTargets = if (resetSelection || gameChanged || gameEnded) {
                            emptyList()
                        } else {
                            current.premoveTargets
                        },
                        pendingPromotion = if (gameEnded && current.pendingPromotion?.isPremove == true) {
                            null
                        } else {
                            current.pendingPromotion
                        },
                    )
                }
                if (gameChanged || plyChanged) {
                    if (game == null) {
                        openingController.clear()
                    } else {
                        openingController.update(game.positionFens, game.variant)
                    }
                }
                ChessSoundRules
                    .forTransition(previous, game, firstEmission = !hasSeenFirstGameEmission)
                    ?.let { soundPlayer?.play(it) }
                hasSeenFirstGameEmission = true
                if (game != null &&
                    game.status == GameStatus.ONGOING &&
                    game.position.turn == _state.value.playerSide &&
                    !_state.value.premoves.isEmpty
                ) {
                    playPremoves(game)
                }
            }
        }
        viewModelScope.launch {
            // The engine ticks at 100 ms for flag-fall precision; only whole-second changes
            // and low-time/active-side flips are worth a state copy and a recomposition.
            engine.clockFlow
                .distinctUntilChangedBy(ClockDisplayKey::of)
                .collect { clock -> _state.update { it.copy(clock = clock) } }
        }
        viewModelScope.launch {
            preferences.state.collect { prefs ->
                soundPlayer?.configure(
                    enabled = prefs.moveSounds,
                    volume = prefs.soundVolume,
                    explosionSounds = prefs.explosionSounds,
                )
                _state.update { current ->
                    current.copy(
                        premoveMode = prefs.premoveMode,
                        premoves = if (prefs.premoves) current.premoves else PremoveQueue(),
                        premoveTargets = if (prefs.premoves) current.premoveTargets else emptyList(),
                        selectedSquare = if (prefs.premoves) current.selectedSquare else null,
                        legalDestinations = if (prefs.premoves) current.legalDestinations else emptySet(),
                        pendingPromotion = if (prefs.premoves) {
                            current.pendingPromotion
                        } else {
                            current.pendingPromotion?.takeUnless { it.isPremove }
                        },
                    )
                }
            }
        }
        viewModelScope.launch {
            sessionRepository.session.collect { session ->
                _state.update {
                    it.copy(
                        session = session,
                        orientationMode = if (session.mode == PlayMode.VS_COMPUTER) {
                            BoardOrientationMode.AUTO_TURN
                        } else {
                            it.orientationMode
                        },
                        flipped = session.mode == PlayMode.VS_COMPUTER && session.playerSide == ChessSide.BLACK,
                        practiceFeedback = if (session.practiceMode) it.practiceFeedback else null,
                        hintMove = if (session.casual) it.hintMove else null,
                        premoves = if (session.mode == PlayMode.VS_COMPUTER) it.premoves else PremoveQueue(),
                        premoveTargets = if (session.mode == PlayMode.VS_COMPUTER) {
                            it.premoveTargets
                        } else {
                            emptyList()
                        },
                        pendingPromotion = if (session.mode == PlayMode.VS_COMPUTER) {
                            it.pendingPromotion
                        } else {
                            it.pendingPromotion?.takeUnless { promotion -> promotion.isPremove }
                        },
                    )
                }
            }
        }
        viewModelScope.launch {
            val settings = engine.getSettings()
            _state.update {
                if (it.isComputerGame) {
                    it.copy(manualOrientation = settings.manualBoardOrientation)
                } else {
                    it.copy(
                        orientationMode = settings.boardOrientationMode,
                        manualOrientation = settings.manualBoardOrientation,
                    )
                }
            }
        }
        viewModelScope.launch {
            val active = engine.activeGame.value ?: engine.restoreLatestOngoingGame().getOrNull()
            if (active == null) {
                createGameForSession()
            }
            maybePlayComputerMove()
        }
    }

    fun onPocketClick(role: ChessPieceRole) {
        val current = _state.value
        val game = current.game ?: return
        if (!current.canInteract || current.pendingPromotion != null) return
        if (game.variant != com.lokeachess.core.rust.ChessVariant.CRAZYHOUSE) return
        val pocket = game.position.pockets.firstOrNull {
            it.side == game.position.turn && it.role == role && it.count > 0
        } ?: return
        val destinations = game.position.legalMoves
            .filter { it.isDrop && dropRole(it.uci) == pocket.role }
            .map { it.toSquare }
            .toSet()
        _state.update {
            it.copy(
                selectedSquare = null,
                selectedPocketRole = if (destinations.isEmpty()) null else role,
                legalDestinations = destinations,
            )
        }
    }

    fun onSquareClick(square: String) {
        val current = _state.value
        val game = current.game ?: return
        if (current.pendingPromotion != null) return
        if (!current.premoves.isEmpty && current.isPlayerTurn) {
            playPremoves(game)
            return
        }
        if (current.canPremove) {
            handlePremoveClick(square)
            return
        }
        if (!current.canInteract) return

        if (game.position.duckPlacementRequired) {
            if (engine.legalDuckMoves().any { it.toSquare == square }) {
                submitDuck(square)
            } else {
                clearSelection()
                soundPlayer?.play(ChessSound.INVALID)
                _state.update { it.copy(duckHint = "The duck needs an empty square.") }
            }
            return
        }

        val pocketRole = current.selectedPocketRole
        if (pocketRole != null) {
            if (square in current.legalDestinations) {
                submitDrop(pocketRole, square)
            } else {
                clearSelection()
                soundPlayer?.play(ChessSound.INVALID)
            }
            return
        }

        val selected = current.selectedSquare
        if (selected == null) {
            selectIfOwnPiece(square)
            return
        }
        if (square == selected) {
            clearSelection()
            return
        }

        val moves = engine.legalMovesFrom(selected)
        if (moves.any { it.toSquare == square }) {
            val promotions = BoardGeometry.promotionOptions(selected, square, moves)
            if (promotions.isNotEmpty()) {
                _state.update {
                    it.copy(pendingPromotion = PendingPromotion(selected, square, promotions))
                }
            } else {
                submitMove(selected, square, null)
            }
            return
        }
        selectIfOwnPiece(square)
    }

    fun choosePromotion(role: ChessPieceRole) {
        val pending = _state.value.pendingPromotion ?: return
        if (pending.isPremove) {
            enqueuePremove(Premove(pending.fromSquare, pending.toSquare, role))
        } else {
            submitMove(pending.fromSquare, pending.toSquare, role)
        }
    }

    fun cancelPromotion() {
        clearSelection()
        _state.update { it.copy(pendingPromotion = null) }
    }

    fun showImportDialog() = _state.update { it.copy(showImportDialog = true, importErrorMessage = null) }

    fun dismissImportDialog() = _state.update { it.copy(showImportDialog = false, importErrorMessage = null) }

    fun dismissPgnDialog() = _state.update { it.copy(pgnDialogText = null) }

    fun exportPgn() {
        viewModelScope.launch {
            engine.exportPgn().onSuccess { pgn ->
                _state.update { it.copy(pgnDialogText = pgn) }
            }.onFailure { error ->
                _state.update { it.copy(errorMessage = error.message ?: "Could not export this game.") }
            }
        }
    }

    fun importPgn(pgn: String) {
        if (pgn.isBlank()) return
        viewModelScope.launch {
            engine.importPgn(pgn, _state.value.session.clockConfig)
                .onSuccess { imported ->
                    clearPremoves()
                    if (imported.variant.isCustomRulesVariant ||
                        _state.value.session.variant.isCustomRulesVariant
                    ) {
                        sessionRepository.startOverTheBoardGame(
                            clockConfig = imported.clockConfig,
                            variant = imported.variant,
                            difficulty = imported.difficulty,
                        )
                    }
                    _state.update {
                        it.copy(showImportDialog = false, importErrorMessage = null, errorMessage = null)
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(importErrorMessage = error.message ?: "Could not import that PGN.") }
                }
        }
    }

    fun importFen(fen: String) {
        if (fen.isBlank()) return
        viewModelScope.launch {
            val session = _state.value.session
            engine.createNewGame(
                whitePlayerName = if (session.mode == PlayMode.VS_COMPUTER) "You" else "White",
                blackPlayerName = if (session.mode == PlayMode.VS_COMPUTER) session.opponentName else "Black",
                clockConfig = session.clockConfig,
                initialFen = fen.trim(),
                variant = session.variant,
                difficulty = session.difficulty,
            ).onSuccess {
                clearPremoves()
                _state.update {
                    it.copy(showImportDialog = false, importErrorMessage = null, errorMessage = null)
                }
            }.onFailure { error ->
                _state.update { it.copy(importErrorMessage = error.message ?: "Could not import that FEN.") }
            }
        }
    }

    fun undo() {
        if (!_state.value.canTakeback) {
            showError(IllegalStateException("Takebacks are only available in casual games"))
            return
        }
        clearPremoves()
        viewModelScope.launch {
            var result = safeEngineCall { engine.undo() }
            if (result.isSuccess && _state.value.isComputerGame) {
                var guard = 0
                while (result.isSuccess &&
                    engine.activeGame.value?.status == GameStatus.ONGOING &&
                    engine.activeGame.value?.position?.turn != _state.value.playerSide &&
                    guard < 2
                ) {
                    result = safeEngineCall { engine.undo() }
                    guard++
                }
            }
            result.onSuccess {
                clearSelection()
                _state.update { it.copy(practiceFeedback = null, hintMove = null) }
                maybePlayComputerMove()
            }.onFailure(::showError)
        }
    }

    fun redo() {
        if (!_state.value.canTakeback) {
            showError(IllegalStateException("Redo is only available in casual games"))
            return
        }
        clearPremoves()
        viewModelScope.launch {
            safeEngineCall { engine.redo() }.onSuccess {
                clearSelection()
                _state.update { it.copy(practiceFeedback = null, hintMove = null) }
                maybePlayComputerMove()
            }.onFailure(::showError)
        }
    }

    fun hint() {
        val current = _state.value
        if (!current.canHint) return
        viewModelScope.launch {
            safeEngineCall {
                engine.analyzeCurrentPosition(
                    EngineSearchLimits(depth = 12, multiPv = 1),
                    _state.value.session.difficulty.engineConfig(),
                )
            }
                .onSuccess { result ->
                    val move = parseUciMove(result.bestMoveUci)
                    if (move == null) {
                        _state.update { it.copy(errorMessage = "The engine returned an unplayable hint") }
                    } else {
                        val san = current.game?.position?.legalMoves
                            ?.firstOrNull { it.uci == result.bestMoveUci }?.san
                        _state.update {
                            it.copy(
                                hintMove = move,
                                practiceFeedback = "Hint: ${san ?: result.bestMoveUci}",
                            )
                        }
                    }
                }
                .onFailure(::showError)
        }
    }

    fun resign(side: ChessSide) {
        clearPremoves()
        viewModelScope.launch {
            safeEngineCall { engine.resign(side) }.onFailure(::showError)
        }
    }

    fun acceptDraw() {
        viewModelScope.launch { safeEngineCall { engine.acceptDrawAgreement() }.onFailure(::showError) }
    }

    fun claimThreefold() {
        viewModelScope.launch { safeEngineCall { engine.claimThreefoldRepetition() }.onFailure(::showError) }
    }

    fun claimFiftyMove() {
        viewModelScope.launch { safeEngineCall { engine.claimFiftyMoveDraw() }.onFailure(::showError) }
    }

    fun pauseClock() {
        viewModelScope.launch { safeEngineCall { engine.pauseClock() }.onFailure(::showError) }
    }

    fun resumeClock() {
        viewModelScope.launch { safeEngineCall { engine.resumeClock() }.onFailure(::showError) }
    }

    fun toggleFlip() {
        val next = if (_state.value.bottomSide == ChessSide.WHITE) ChessSide.BLACK else ChessSide.WHITE
        setManualOrientation(next)
    }

    fun setOrientationMode(mode: BoardOrientationMode) {
        viewModelScope.launch {
            val current = engine.getSettings()
            engine.saveSettings(current.copy(boardOrientationMode = mode))
            _state.update { it.copy(orientationMode = mode) }
        }
    }

    fun setManualOrientation(side: ChessSide) {
        viewModelScope.launch {
            val current = engine.getSettings()
            engine.saveSettings(
                current.copy(
                    boardOrientationMode = if (side == ChessSide.WHITE) {
                        BoardOrientationMode.MANUAL_WHITE
                    } else {
                        BoardOrientationMode.MANUAL_BLACK
                    },
                    manualBoardOrientation = side,
                ),
            )
            _state.update {
                it.copy(
                    orientationMode = if (side == ChessSide.WHITE) {
                        BoardOrientationMode.MANUAL_WHITE
                    } else {
                        BoardOrientationMode.MANUAL_BLACK
                    },
                    manualOrientation = side,
                )
            }
        }
    }

    fun startNewGame() {
        clearPremoves()
        viewModelScope.launch { createGameForSession() }
    }

    fun onAppBackgrounded() {
        soundPlayer?.pause()
        viewModelScope.launch { safeEngineCall { engine.onAppBackgrounded() }.onFailure(::showError) }
    }

    fun onAppForegrounded() {
        soundPlayer?.resume()
        viewModelScope.launch {
            safeEngineCall { engine.onAppForegrounded() }.onFailure(::showError)
            maybePlayComputerMove()
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun handlePremoveClick(square: String) {
        val current = _state.value
        val game = current.game ?: return
        val selected = current.selectedSquare
        val normalized = BoardGeometry.normalizeSquare(square)

        if (selected == null) {
            if (PremoveRules.isCancelTap(current.premoves, normalized)) {
                clearPremoves()
                clearSelection()
                return
            }
            val piece = BoardGeometry.pieceAt(game.position.pieces, normalized)
            if (piece?.side == current.playerSide) {
                selectPremoveOrigin(normalized)
            } else {
                clearPremoves()
                clearSelection()
            }
            return
        }

        if (normalized == selected) {
            clearSelection()
            return
        }
        val target = current.premoveTargets.firstOrNull { it.square == normalized }
        if (target != null) {
            val promotions = PremoveRules.promotionChoices(target)
            if (promotions.isNotEmpty()) {
                _state.update {
                    it.copy(
                        pendingPromotion = PendingPromotion(
                            fromSquare = selected,
                            toSquare = normalized,
                            options = promotions,
                            isPremove = true,
                        ),
                    )
                }
            } else {
                enqueuePremove(Premove(selected, normalized))
            }
            return
        }
        val piece = BoardGeometry.pieceAt(game.position.pieces, normalized)
        if (piece?.side == current.playerSide) {
            selectPremoveOrigin(normalized)
        } else {
            clearPremoves()
            clearSelection()
        }
    }

    private fun selectPremoveOrigin(square: String) {
        val game = _state.value.game ?: return
        val requestId = ++premoveQueryId
        premoveQueryJob?.cancel()
        _state.update {
            it.copy(
                selectedSquare = square,
                selectedPocketRole = null,
                legalDestinations = emptySet(),
                premoveTargets = emptyList(),
                pendingPromotion = null,
            )
        }
        val assumed = _state.value.premoves.moves
        val query = PremoveTargetQuery(
            gameId = game.gameId,
            ply = game.currentPly,
            variant = game.variant,
            fen = game.position.fen,
            fromSquare = square,
            assumed = assumed,
        )
        premoveTargetCache[query]?.let { cached ->
            applyPremoveTargets(game, requestId, cached)
            return
        }
        premoveQueryJob = viewModelScope.launch {
            safeEngineCall { engine.premoveTargets(square, assumed) }
                .onSuccess { targets ->
                    if (requestId != premoveQueryId) return@onSuccess
                    premoveTargetCache[query] = targets
                    applyPremoveTargets(game, requestId, targets)
                }
                .onFailure {
                    if (requestId == premoveQueryId) clearSelection()
                }
        }
    }

    private fun applyPremoveTargets(
        game: ChessGameState,
        requestId: Int,
        targets: List<PremoveTarget>,
    ) {
        if (requestId != premoveQueryId) return
        val latest = _state.value
        if (latest.game?.gameId != game.gameId ||
            latest.game?.currentPly != game.currentPly ||
            !latest.canPremove
        ) {
            return
        }
        _state.update {
            it.copy(
                legalDestinations = PremoveRules.targets(targets),
                premoveTargets = targets,
            )
        }
    }

    private fun enqueuePremove(premove: Premove) {
        _state.update {
            it.copy(
                premoves = it.premoves.enqueue(premove, it.premoveMode),
                pendingPromotion = null,
                selectedSquare = null,
                selectedPocketRole = null,
                legalDestinations = emptySet(),
                premoveTargets = emptyList(),
            )
        }
    }

    /**
     * Plays the head of the premove queue once it is the player's turn. The clock pays the flat
     * premove cost, because the engine plays the move instantly instead of the player thinking.
     */
    private fun playPremoves(game: ChessGameState) {
        val current = _state.value
        if (current.premoveMode == PremoveMode.OFF ||
            game.status != GameStatus.ONGOING ||
            game.position.turn != current.playerSide
        ) {
            clearPremoves()
            return
        }
        when (val resolution = PremoveRules.resolve(current.premoves, game.position)) {
            is PremoveResolution.Play -> {
                _state.update { it.copy(premoves = resolution.remaining) }
                submitMove(
                    from = resolution.premove.fromSquare,
                    to = resolution.premove.toSquare,
                    promotion = resolution.premove.promotion,
                    isPremove = true,
                )
            }
            PremoveResolution.DropAll -> clearPremoves()
            PremoveResolution.Idle -> Unit
        }
    }

    private fun cancelPremoveQuery() {
        premoveQueryId++
        premoveQueryJob?.cancel()
        premoveQueryJob = null
    }

    private fun clearPremoves() {
        cancelPremoveQuery()
        _state.update {
            it.copy(
                premoves = PremoveQueue(),
                premoveTargets = emptyList(),
                pendingPromotion = it.pendingPromotion?.takeUnless { promotion -> promotion.isPremove },
            )
        }
    }

    private fun selectIfOwnPiece(square: String) {
        val game = _state.value.game ?: return
        val piece = BoardGeometry.pieceAt(game.position.pieces, square)
        if (piece != null && piece.side == game.position.turn) {
            val moves = engine.legalMovesFrom(square)
            _state.update {
                it.copy(
                    selectedSquare = square,
                    legalDestinations = BoardGeometry.destinationSquares(square, moves),
                )
            }
        } else {
            // Tapping an enemy piece that cannot be taken is an attempt; tapping empty space is
            // just a deselect and stays silent.
            val refusedCapture = piece != null && _state.value.selectedSquare != null
            clearSelection()
            if (refusedCapture) soundPlayer?.play(ChessSound.INVALID)
        }
    }

    private fun clearSelection() {
        cancelPremoveQuery()
        _state.update {
            it.copy(
                selectedSquare = null,
                selectedPocketRole = null,
                legalDestinations = emptySet(),
                premoveTargets = emptyList(),
                duckHint = null,
            )
        }
    }

    private fun practiceFeedback(
        before: ChessGameState?,
        after: ChessGameState,
        bestMoveUci: String?,
    ): String? {
        if (bestMoveUci == null) return null
        val played = after.activeMoves.lastOrNull()?.uci ?: return null
        if (played == bestMoveUci) return "Practice: best move."
        // Duck Chess engine moves carry the duck placement: "e2e4,e4e5".
        val bestPiece = bestMoveUci.substringBefore(',')
        val bestDuck = bestMoveUci.substringAfter(',', "").takeIf { it.isNotEmpty() }?.takeLast(2)
        if (bestDuck != null && played == bestPiece) {
            return "Practice: engine duck square $bestDuck."
        }
        val bestSan = before?.position?.legalMoves?.firstOrNull { it.uci == bestPiece }?.san
        return "Practice: engine preferred ${bestSan ?: bestPiece}."
    }

    private fun parseUciMove(uci: String): Pair<String, String>? {
        if (uci.length < 4 || uci[1] == '@') return null
        return uci.substring(0, 2) to uci.substring(2, 4)
    }

    private fun submitDuck(toSquare: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedSquare = null,
                    selectedPocketRole = null,
                    legalDestinations = emptySet(),
                    errorMessage = null,
                )
            }
            safeEngineCall { engine.submitDuckMove(toSquare) }
                .onSuccess {
                    maybePlayComputerMove()
                }
                .onFailure(::showError)
        }
    }

    private fun submitDrop(role: ChessPieceRole, toSquare: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedSquare = null,
                    selectedPocketRole = null,
                    legalDestinations = emptySet(),
                    errorMessage = null,
                )
            }
            safeEngineCall { engine.submitUciMove("${role.name.first()}@$toSquare") }
                .onSuccess {
                    maybePlayComputerMove()
                }
                .onFailure(::showError)
        }
    }

    private fun dropRole(uci: String): ChessPieceRole? =
        uci.firstOrNull()?.let { letter ->
            ChessPieceRole.entries.firstOrNull { it.name.first() == letter.uppercaseChar() }
        }

    private fun submitMove(
        from: String,
        to: String,
        promotion: ChessPieceRole?,
        isPremove: Boolean = false,
    ) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    pendingPromotion = null,
                    selectedSquare = null,
                    selectedPocketRole = null,
                    legalDestinations = emptySet(),
                    errorMessage = null,
                )
            }
            val practice = _state.value.session.practiceMode && _state.value.isPlayerTurn
            val before = engine.activeGame.value
            val bestMove = if (practice) {
                safeEngineCall {
                    engine.analyzeCurrentPosition(
                        EngineSearchLimits(depth = 10, multiPv = 1),
                        _state.value.session.difficulty.engineConfig(),
                    )
                }.getOrNull()
            } else {
                null
            }
            if (isPremove) {
                safeEngineCall { engine.chargePremoveCost(_state.value.playerSide) }
            }
            safeEngineCall { engine.submitMove(from, to, promotion) }.onSuccess { updated ->
                val feedback = practiceFeedback(before, updated, bestMove?.bestMoveUci)
                _state.update { it.copy(practiceFeedback = feedback, hintMove = null) }
                maybePlayComputerMove()
            }.onFailure(::showError)
        }
    }

    fun resumeComputerIfNeeded() {
        maybePlayComputerMove()
    }

    private fun maybePlayComputerMove() {
        val current = _state.value
        val session = sessionRepository.session.value
        val game = engine.activeGame.value ?: return
        if (session.mode != PlayMode.VS_COMPUTER) return
        if (game.status != GameStatus.ONGOING) return
        // A duck placement belongs to the side that just moved, so the engine waits.
        if (game.position.duckPlacementRequired) return
        if (game.position.turn == session.playerSide) return
        if (computerMoveInFlight) return

        computerMoveInFlight = true
        viewModelScope.launch {
            _state.update { it.copy(isComputerThinking = true, errorMessage = null) }
            val config = session.difficulty.engineConfig().copy(presetName = session.difficulty.displayName)
            val result = safeEngineCall { engine.requestComputerMove(config) }
            computerMoveInFlight = false
            _state.update { it.copy(isComputerThinking = false) }
            result.onFailure { error ->
                if (error is StockfishError.UnsupportedConfiguration) {
                    playFallbackComputerMove()
                } else if (error !is StockfishError.SearchCancelled) {
                    _state.update {
                        it.copy(errorMessage = "Stockfish: ${error.message ?: "search failed"}")
                    }
                }
            }
            if (result.isSuccess) {
                maybePlayComputerMove()
            }
        }
    }

    private suspend fun playFallbackComputerMove() {
        val game = engine.activeGame.value ?: return
        val moves = game.position.legalMoves
        if (moves.isEmpty()) return
        safeEngineCall { engine.submitUciMove(moves.random().uci) }.onFailure(::showError)
    }

    private suspend fun createGameForSession() {
        clearPremoves()
        val session = sessionRepository.session.value
        val game = _state.value.game
        val opponent = session.difficulty.displayName
        val whiteName: String
        val blackName: String
        if (session.mode == PlayMode.VS_COMPUTER) {
            whiteName = if (session.playerSide == ChessSide.WHITE) "You" else opponent
            blackName = if (session.playerSide == ChessSide.BLACK) "You" else opponent
        } else {
            whiteName = game?.whitePlayerName ?: "Player 1"
            blackName = game?.blackPlayerName ?: "Player 2"
        }
        safeEngineCall {
            engine.createNewGame(
                whitePlayerName = whiteName,
                blackPlayerName = blackName,
                clockConfig = session.clockConfig,
                initialFen = session.fromPositionFen.takeIf {
                    session.variant == com.lokeachess.core.rust.ChessVariant.FROM_POSITION
                },
                startClockImmediately = true,
                variant = session.variant,
                difficulty = session.difficulty,
            )
        }.onSuccess {
            _state.update {
                it.copy(
                    practiceFeedback = null,
                    hintMove = null,
                    orientationMode = if (session.mode == PlayMode.VS_COMPUTER) {
                        BoardOrientationMode.AUTO_TURN
                    } else {
                        it.orientationMode
                    },
                )
            }
            clearSelection()
            maybePlayComputerMove()
        }.onFailure(::showError)
    }

    private fun showError(error: Throwable) {
        android.util.Log.w("LokeachessGame", "Game operation failed", error)
        _state.update { it.copy(errorMessage = error.message ?: "Something went wrong") }
    }

    override fun onCleared() {
        cancelPremoveQuery()
        soundPlayer?.release()
        super.onCleared()
    }
}

internal fun resolveBottomSide(
    orientationMode: BoardOrientationMode,
    isComputerGame: Boolean,
    playerSide: ChessSide,
    flipped: Boolean,
): ChessSide = when (orientationMode) {
    BoardOrientationMode.MANUAL_WHITE -> ChessSide.WHITE
    BoardOrientationMode.MANUAL_BLACK -> ChessSide.BLACK
    BoardOrientationMode.AUTO_TURN -> when {
        isComputerGame -> playerSide
        flipped -> ChessSide.BLACK
        else -> ChessSide.WHITE
    }
}
