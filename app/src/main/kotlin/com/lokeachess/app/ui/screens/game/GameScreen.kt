package com.lokeachess.app.ui.screens.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.data.PlayMode
import com.lokeachess.app.data.formatClock
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.CheckBadge
import com.lokeachess.app.ui.components.ConfirmationDialog
import com.lokeachess.app.ui.components.FocusedSurface
import com.lokeachess.app.ui.components.PlayerBar
import com.lokeachess.app.ui.components.PocketRow
import com.lokeachess.app.ui.components.PromotionDialog
import com.lokeachess.app.ui.components.ResultBanner
import com.lokeachess.core.designsystem.components.LokeActionPill
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeBorderedSurface
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.chess.catalog.RecognizedOpening
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.PremoveQueue
import com.lokeachess.core.rust.ChessDrawReason
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import kotlinx.coroutines.delay

@Composable
fun GameScreen(
    state: GameUiState,
    onSquareClick: (String) -> Unit,
    onPocketClick: (com.lokeachess.core.rust.ChessPieceRole) -> Unit,
    onChoosePromotion: (com.lokeachess.core.rust.ChessPieceRole) -> Unit,
    onCancelPromotion: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onHint: () -> Unit,
    onResign: (ChessSide) -> Unit,
    onAcceptDraw: () -> Unit,
    onClaimThreefold: () -> Unit,
    onClaimFiftyMove: () -> Unit,
    onStartNewGame: () -> Unit,
    onFlipBoard: () -> Unit,
    onBack: () -> Unit,
    onAppBackgrounded: () -> Unit,
    onAppForegrounded: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowImport: () -> Unit,
    onExportPgn: () -> Unit,
    onImportPgn: (String) -> Unit,
    onImportFen: (String) -> Unit,
    onDismissImport: () -> Unit,
    onDismissPgn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val game = state.game
    val clock = state.clock ?: game?.clock
    var showResignDialog by remember { mutableStateOf(false) }
    var showDrawDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var atomicEffectSquares by remember(game?.gameId) { mutableStateOf<Set<String>>(emptySet()) }
    var captureEffectSquares by remember(game?.gameId) { mutableStateOf<Set<String>>(emptySet()) }
    var observedMoveCount by remember(game?.gameId) { mutableIntStateOf(game?.moves?.size ?: 0) }

    LaunchedEffect(game?.gameId, game?.moves?.size) {
        val current = game ?: return@LaunchedEffect
        val moveCount = current.moves.size
        if (moveCount > observedMoveCount) {
            val lastMove = current.lastMove
            val squares = com.lokeachess.app.ui.components.BoardGeometry.captureEffectSquares(
                variant = current.variant,
                uci = lastMove?.uci,
                isCapture = lastMove?.capturedPiece != null,
            )
            if (current.variant == ChessVariant.ATOMIC) {
                atomicEffectSquares = squares
            } else {
                captureEffectSquares = squares
            }
            if (squares.isNotEmpty()) {
                delay(700)
                atomicEffectSquares = emptySet()
                captureEffectSquares = emptySet()
            }
        }
        observedMoveCount = moveCount
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> onAppBackgrounded()
                Lifecycle.Event.ON_START -> onAppForegrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    FocusedSurface(modifier = modifier) {
        if (game == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text(
                    text = if (state.isLoading) "Preparing the board…" else "No active game",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            return@FocusedSurface
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val wide = maxWidth >= 700.dp
            val bottomSide = state.bottomSide
            val topSide = bottomSide.opposite()
            val clockSnapshot = clock

            val board: @Composable (Modifier) -> Unit = { boardModifier ->
                ChessBoard(
                    pieces = game.position.pieces,
                    onSquareClick = onSquareClick,
                    modifier = boardModifier,
                    flipped = bottomSide == ChessSide.BLACK,
                    selectedSquare = state.selectedSquare,
                    legalDestinations = if (state.canInteract || state.canPremove) {
                        state.legalDestinations
                    } else {
                        emptySet()
                    },
                    premoveOrigins = state.premoveOriginSquares,
                    premoveTargets = state.premoveDestinationSquares,
                    lastMoveSquares = lastMoveSquares(game),
                    checkSquare = if (game.position.isCheck) {
                        com.lokeachess.app.ui.components.BoardGeometry.kingSquare(
                            pieces = game.position.pieces,
                            side = game.position.turn,
                        )
                    } else {
                        null
                    },
                    showCoordinates = preferences.showCoordinates,
                    highlightLegalMoves = preferences.highlightLegalMoves,
                    hintSquare = state.hintMove?.first,
                    hintTargetSquare = state.hintMove?.second,
                    enabled = state.canInteract || state.canPremove,
                    animatePieces = true,
                    explosionSquares = atomicEffectSquares,
                    captureSquares = captureEffectSquares,
                    duckSquare = game.position.duckSquare,
                )
            }

            if (wide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(LokeSpacing.Lg),
                    horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Xl),
                ) {
                    BoxWithConstraints(modifier = Modifier.weight(1.2f)) {
                        val boardMax = (maxHeight - 64.dp).coerceAtLeast(160.dp)
                        Column {
                            GameHeader(
                                state = state,
                                onBack = onBack,
                                onFlipBoard = onFlipBoard,
                                onRedo = onRedo,
                                onHint = onHint,
                                onShowImport = onShowImport,
                                onExportPgn = onExportPgn,
                                onOpenSettings = onOpenSettings,
                            )
                            Spacer(modifier = Modifier.height(LokeSpacing.Md))
                            board(
                                Modifier
                                    .widthIn(max = boardMax)
                                    .fillMaxWidth(),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
                    ) {
                        GamePanel(
                            state = state,
                            game = game,
                            clock = clockSnapshot,
                            topSide = topSide,
                            bottomSide = bottomSide,
                            onUndo = onUndo,
                            onShowDraw = { showDrawDialog = true },
                            onShowResign = { showResignDialog = true },
                            onShowReset = { showResetDialog = true },
                            onStartNewGame = onStartNewGame,
                            onPocketClick = onPocketClick,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = LokeSpacing.PageMargin)
                        .padding(top = LokeSpacing.Lg, bottom = LokeSpacing.Xl),
                    verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
                ) {
                    GameHeader(
                        state = state,
                        onBack = onBack,
                        onFlipBoard = onFlipBoard,
                        onRedo = onRedo,
                        onHint = onHint,
                        onShowImport = onShowImport,
                        onExportPgn = onExportPgn,
                        onOpenSettings = onOpenSettings,
                    )
                    PlayerBar(
                        name = playerName(game, topSide),
                        sideLabel = sideInitial(topSide),
                        clockText = clockText(clockSnapshot, game, topSide),
                        active = game.position.turn == topSide && game.status == GameStatus.ONGOING,
                        subtitle = playerSubtitle(game, topSide, state),
                        captured = capturesFor(game, topSide),
                        lowTime = isLowTime(clockSnapshot, topSide),
                        checksRemaining = if (game.variant == com.lokeachess.core.rust.ChessVariant.THREE_CHECK) {
                            game.position.remainingChecksWhite.takeIf { topSide == ChessSide.WHITE }
                                ?: game.position.remainingChecksBlack.takeIf { topSide == ChessSide.BLACK }
                        } else {
                            null
                        },
                    )
                    PocketRow(
                        pieces = pocketsFor(game, topSide),
                        selectedRole = state.selectedPocketRole,
                        enabled = state.canInteract && game.position.turn == topSide,
                        onPieceClick = onPocketClick,
                    )
                    board(Modifier.fillMaxWidth())
                    PlayerBar(
                        name = playerName(game, bottomSide),
                        sideLabel = sideInitial(bottomSide),
                        clockText = clockText(clockSnapshot, game, bottomSide),
                        active = game.position.turn == bottomSide && game.status == GameStatus.ONGOING,
                        subtitle = playerSubtitle(game, bottomSide, state),
                        captured = capturesFor(game, bottomSide),
                        lowTime = isLowTime(clockSnapshot, bottomSide),
                        checksRemaining = if (game.variant == com.lokeachess.core.rust.ChessVariant.THREE_CHECK) {
                            game.position.remainingChecksWhite.takeIf { bottomSide == ChessSide.WHITE }
                                ?: game.position.remainingChecksBlack.takeIf { bottomSide == ChessSide.BLACK }
                        } else {
                            null
                        },
                    )
                    PocketRow(
                        pieces = pocketsFor(game, bottomSide),
                        selectedRole = state.selectedPocketRole,
                        enabled = state.canInteract && game.position.turn == bottomSide,
                        onPieceClick = onPocketClick,
                    )
                    if (state.isComputerThinking) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "${state.session.opponentName} is thinking…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (!state.premoves.isEmpty) {
                        val premoveText = remember(state.premoves) { premoveSummary(state.premoves) }
                        Text(
                            text = premoveText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    state.opening?.let { opening -> OpeningLine(opening) }
                    GameStatusArea(game = game, onStartNewGame = onStartNewGame, duckHint = state.duckHint)
                    MoveListCard(game = game)
                    GameActionStrip(
                        state = state,
                        onUndo = onUndo,
                        onShowDraw = { showDrawDialog = true },
                        onShowResign = { showResignDialog = true },
                        onShowReset = { showResetDialog = true },
                    )
                    if (state.practiceFeedback != null) {
                        Text(
                            text = state.practiceFeedback,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (state.errorMessage != null) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }

    val pendingPromotion = state.pendingPromotion
    if (pendingPromotion != null && game != null) {
        PromotionDialog(
            side = game.position.turn,
                        onSelect = onChoosePromotion,
            onDismiss = onCancelPromotion,
        )
    }

    if (showResignDialog && game != null) {
        val resignSide = if (state.isComputerGame) state.playerSide else game.position.turn
        ConfirmationDialog(
            title = "Resign as ${sideName(resignSide)}?",
            message = "The game will end immediately and the result is saved.",
            confirmLabel = "Resign",
            destructive = true,
            onConfirm = {
                showResignDialog = false
                onResign(resignSide)
            },
            onDismiss = { showResignDialog = false },
        )
    }

    if (showDrawDialog && game != null) {
        DrawDialog(
            game = game,
            onAcceptDraw = {
                showDrawDialog = false
                onAcceptDraw()
            },
            onClaimThreefold = {
                showDrawDialog = false
                onClaimThreefold()
            },
            onClaimFifty = {
                showDrawDialog = false
                onClaimFiftyMove()
            },
            onDismiss = { showDrawDialog = false },
        )
    }

    if (showResetDialog) {
        ConfirmationDialog(
            title = "Start a new game?",
            message = "The current game stays saved in your history. A fresh game starts with the same settings.",
            confirmLabel = "New game",
            onConfirm = {
                showResetDialog = false
                onStartNewGame()
            },
            onDismiss = { showResetDialog = false },
        )
    }

    if (state.showImportDialog) {
        GameImportDialog(
            errorMessage = state.importErrorMessage,
            onImportPgn = onImportPgn,
            onImportFen = onImportFen,
            onDismiss = onDismissImport,
        )
    }

    state.pgnDialogText?.let { pgn ->
        GamePgnDialog(pgn = pgn, onDismiss = onDismissPgn)
    }
}

@Composable
private fun GameHeader(
    state: GameUiState,
    onBack: () -> Unit,
    onFlipBoard: () -> Unit,
    onRedo: () -> Unit,
    onHint: () -> Unit,
    onShowImport: () -> Unit,
    onExportPgn: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LokeIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (state.isComputerGame) {
                    state.session.opponentName
                } else {
                    "Over the board"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = if (state.game?.status == GameStatus.ONGOING) {
                    if (state.isComputerGame) "Play vs Computer" else "Pass & play"
                } else {
                    "Game over · ${state.game?.status?.name?.lowercase()?.replace('_', ' ') ?: "finished"}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            LokeIconButton(
                icon = Icons.Filled.MoreVert,
                contentDescription = "Game menu",
                onClick = { menuExpanded = true },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            )
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("Import PGN or FEN") },
                    onClick = {
                        menuExpanded = false
                        onShowImport()
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
                DropdownMenuItem(
                    text = { Text("Export PGN") },
                    onClick = {
                        menuExpanded = false
                        onExportPgn()
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
                DropdownMenuItem(
                    text = { Text("Hint") },
                    onClick = {
                        menuExpanded = false
                        onHint()
                    },
                    enabled = state.canHint,
                    modifier = Modifier.heightIn(min = 56.dp),
                )
                DropdownMenuItem(
                    text = { Text("Redo move") },
                    onClick = {
                        menuExpanded = false
                        onRedo()
                    },
                    enabled = state.game?.canRedo == true && state.canTakeback,
                    modifier = Modifier.heightIn(min = 56.dp),
                )
                DropdownMenuItem(
                    text = { Text("Flip board") },
                    onClick = {
                        menuExpanded = false
                        onFlipBoard()
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
                DropdownMenuItem(
                    text = { Text("Game settings") },
                    onClick = {
                        menuExpanded = false
                        onOpenSettings()
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
    }
}

@Composable
private fun GamePanel(
    state: GameUiState,
    game: ChessGameState,
    clock: ClockSnapshot?,
    topSide: ChessSide,
    bottomSide: ChessSide,
    onUndo: () -> Unit,
    onShowDraw: () -> Unit,
    onShowResign: () -> Unit,
    onShowReset: () -> Unit,
    onStartNewGame: () -> Unit,
    onPocketClick: (com.lokeachess.core.rust.ChessPieceRole) -> Unit,
) {
    val preferences = LocalAppPreferences.current
    PlayerBar(
        name = playerName(game, topSide),
        sideLabel = sideInitial(topSide),
        clockText = clockText(clock, game, topSide),
        active = game.position.turn == topSide && game.status == GameStatus.ONGOING,
        subtitle = playerSubtitle(game, topSide, state),
        captured = capturesFor(game, topSide),
        lowTime = isLowTime(clock, topSide),
        checksRemaining = if (game.variant == com.lokeachess.core.rust.ChessVariant.THREE_CHECK) {
            game.position.remainingChecksWhite.takeIf { topSide == ChessSide.WHITE }
                ?: game.position.remainingChecksBlack.takeIf { topSide == ChessSide.BLACK }
        } else {
            null
        },
    )
    PocketRow(
        pieces = pocketsFor(game, topSide),
        selectedRole = state.selectedPocketRole,
        enabled = state.canInteract && game.position.turn == topSide,
        onPieceClick = onPocketClick,
    )
    if (state.isComputerThinking) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                text = "${state.session.opponentName} is thinking…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    PlayerBar(
        name = playerName(game, bottomSide),
        sideLabel = sideInitial(bottomSide),
        clockText = clockText(clock, game, bottomSide),
        active = game.position.turn == bottomSide && game.status == GameStatus.ONGOING,
        subtitle = playerSubtitle(game, bottomSide, state),
        captured = capturesFor(game, bottomSide),
        lowTime = isLowTime(clock, bottomSide),
        checksRemaining = if (game.variant == com.lokeachess.core.rust.ChessVariant.THREE_CHECK) {
            game.position.remainingChecksWhite.takeIf { bottomSide == ChessSide.WHITE }
                ?: game.position.remainingChecksBlack.takeIf { bottomSide == ChessSide.BLACK }
        } else {
            null
        },
    )
    PocketRow(
        pieces = pocketsFor(game, bottomSide),
        selectedRole = state.selectedPocketRole,
        enabled = state.canInteract && game.position.turn == bottomSide,
        onPieceClick = onPocketClick,
    )
    GameStatusArea(game = game, onStartNewGame = onStartNewGame, duckHint = state.duckHint)
    MoveListCard(game = game)
    GameActionStrip(
        state = state,
        onUndo = onUndo,
        onShowDraw = onShowDraw,
        onShowResign = onShowResign,
        onShowReset = onShowReset,
    )
    if (state.practiceFeedback != null) {
        Text(
            text = state.practiceFeedback,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    if (state.errorMessage != null) {
        Text(
            text = state.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun GameStatusArea(
    game: ChessGameState,
    onStartNewGame: () -> Unit,
    duckHint: String? = null,
) {
    val tints = LocalLokeTints.current
    when (game.status) {
        GameStatus.ONGOING -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (game.position.isCheck) CheckBadge()
                if (duckHint != null) {
                    Text(
                        text = duckHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = if (game.position.duckPlacementRequired) {
                        "${sideName(game.position.turn)}: place the duck on an empty square"
                    } else {
                        "${sideName(game.position.turn)} to move · Move ${game.position.fullmoveNumber}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        GameStatus.CHECKMATE, GameStatus.VARIANT_WIN -> {
            val winner = game.winner?.let(::sideName) ?: "Game"
            val loser = game.winner?.opposite()
            val kingCaptured = loser != null && game.position.pieces.none { piece ->
                piece.piece.role == com.lokeachess.core.rust.ChessPieceRole.KING &&
                    piece.piece.side == loser
            }
            ResultBanner(
                title = when {
                    game.status != GameStatus.VARIANT_WIN -> "Checkmate — $winner wins"
                    // Duck Chess ends on a king capture; other variant wins come from a rule.
                    kingCaptured -> "$winner captures the king"
                    else -> "$winner wins by variant rule"
                },
                detail = "The result is saved to your game history.",
            )
            LokePrimaryButton(
                text = "Rematch",
                onClick = onStartNewGame,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        GameStatus.DRAW -> {
            ResultBanner(
                title = "Draw",
                detail = drawReasonLabel(game.drawReason),
            )
            LokePrimaryButton(
                text = "Play again",
                onClick = onStartNewGame,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        GameStatus.TIMEOUT -> {
            ResultBanner(
                title = "Time's up — ${game.winner?.let(::sideName) ?: "opponent"} wins",
                detail = "A player ran out of time.",
                isPositive = false,
            )
            LokePrimaryButton(
                text = "Rematch",
                onClick = onStartNewGame,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        GameStatus.RESIGNED -> {
            ResultBanner(
                title = "${game.winner?.let(::sideName) ?: "Opponent"} wins by resignation",
                detail = "The result is saved to your game history.",
                isPositive = false,
            )
            LokePrimaryButton(
                text = "Rematch",
                onClick = onStartNewGame,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (game.status == GameStatus.ONGOING && game.clockConfig.isUntimed) {
        Surface(
            color = tints.washButter,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Untimed game · take your time",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/** The named opening of the current position, one compact line above the status area. */
@Composable
private fun OpeningLine(opening: RecognizedOpening) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = opening.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = if (opening.inBook) opening.eco else "${opening.eco} · out of book",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MoveListCard(game: ChessGameState) {
    LokeBorderedSurface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LokeSectionLabel(text = "Moves")
                Text(
                    text = "${game.currentPly} plies · ${game.status.name.lowercase().replace('_', ' ')}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val moves = game.activeMoves
            if (moves.isEmpty()) {
                Text(
                    text = "No moves yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val duckGame = game.variant == com.lokeachess.core.rust.ChessVariant.DUCK_CHESS
                var duckMoveNumber = game.initialFen.split(' ')
                    .getOrNull(5)
                    ?.toIntOrNull()
                    ?.coerceAtLeast(1)
                    ?: 1
                moves.chunked(2).forEachIndexed { index, pair ->
                    val firstSide = pair[0].movedSide
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (duckGame) {
                                "$duckMoveNumber${if (firstSide == ChessSide.WHITE) "." else "..."}"
                            } else {
                                "${index + 1}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = pair[0].san,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (pair.size > 1) {
                            Text(
                                text = pair[1].san,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (duckGame && firstSide == ChessSide.BLACK) {
                        duckMoveNumber += 1
                    }
                }
            }
        }
    }
}

@Composable
private fun GameImportDialog(
    errorMessage: String?,
    onImportPgn: (String) -> Unit,
    onImportFen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pgn by remember { mutableStateOf("") }
    var fen by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import a game") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pgn,
                    onValueChange = { pgn = it },
                    label = { Text("PGN") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                LokeTonalButton(
                    text = "Import PGN",
                    onClick = { onImportPgn(pgn) },
                    enabled = pgn.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fen,
                    onValueChange = { fen = it },
                    label = { Text("FEN") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                LokeTonalButton(
                    text = "Import FEN",
                    onClick = { onImportFen(fen) },
                    enabled = fen.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text("Close") }
        },
    )
}

@Composable
private fun GamePgnDialog(pgn: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Game PGN") },
        text = {
            SelectionContainer {
                Text(
                    text = pgn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        confirmButton = {
            LokeTonalButton(
                text = "Copy PGN",
                onClick = {
                    clipboard.setText(AnnotatedString(pgn))
                    onDismiss()
                },
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text("Close") }
        },
    )
}

@Composable
private fun GameActionStrip(
    state: GameUiState,
    onUndo: () -> Unit,
    onShowDraw: () -> Unit,
    onShowResign: () -> Unit,
    onShowReset: () -> Unit,
) {
    val tints = LocalLokeTints.current
    val ongoing = state.game?.status == GameStatus.ONGOING
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LokeActionPill(
                text = "Undo",
                icon = Icons.AutoMirrored.Filled.Undo,
                onClick = onUndo,
                enabled = state.game?.canUndo == true && state.canTakeback,
                modifier = Modifier.weight(1f),
            )
            LokeActionPill(
                text = "Draw",
                icon = Icons.Filled.Handshake,
                onClick = onShowDraw,
                enabled = ongoing,
                containerColor = tints.washLilac,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LokeActionPill(
                text = "Resign",
                icon = Icons.Filled.Flag,
                onClick = onShowResign,
                enabled = ongoing,
                containerColor = tints.washBlush,
                contentColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
            LokeActionPill(
                text = "Reset",
                icon = Icons.Filled.RestartAlt,
                onClick = onShowReset,
                containerColor = tints.washButter,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DrawDialog(
    game: ChessGameState,
    onAcceptDraw: () -> Unit,
    onClaimThreefold: () -> Unit,
    onClaimFifty: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "End the game", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Agree a draw, or claim a draw the rules already allow.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onAcceptDraw, modifier = Modifier.heightIn(min = 56.dp)) {
                    Text(text = "Agree to a draw")
                }
                TextButton(onClick = onClaimThreefold, modifier = Modifier.heightIn(min = 56.dp), enabled = game.position.canClaimThreefoldRepetition) {
                    Text(
                        text = if (game.position.canClaimThreefoldRepetition) {
                            "Claim threefold repetition"
                        } else {
                            "Threefold repetition (not available)"
                        },
                    )
                }
                TextButton(onClick = onClaimFifty, modifier = Modifier.heightIn(min = 56.dp), enabled = game.position.canClaimFiftyMoveRule) {
                    Text(
                        text = if (game.position.canClaimFiftyMoveRule) {
                            "Claim fifty-move rule"
                        } else {
                            "Fifty-move rule (not available)"
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text(text = "Keep playing") }
        },
    )
}

private fun lastMoveSquares(game: ChessGameState): Set<String> {
    val uci = game.lastMove?.uci ?: return emptySet()
    if (uci.length < 4) return emptySet()
    if (uci[1] == '@') return setOf(uci.substring(2, 4))
    return setOf(uci.substring(0, 2), uci.substring(2, 4))
}

private fun playerName(game: ChessGameState, side: ChessSide): String =
    if (side == ChessSide.WHITE) game.whitePlayerName else game.blackPlayerName

private fun playerSubtitle(game: ChessGameState, side: ChessSide, state: GameUiState): String {
    val rating = when {
        state.isComputerGame && side != state.playerSide -> "${difficultyRating(state.session.difficulty.level)} rated"
        state.isComputerGame -> "You · unrated"
        else -> "Unrated"
    }
    val turn = when {
        game.status != GameStatus.ONGOING -> "Game over"
        game.position.turn != side -> "Waiting"
        state.isComputerGame && side != state.playerSide -> "Thinking"
        state.isComputerGame -> "Your turn"
        else -> "Your turn · Move ${game.position.fullmoveNumber}"
    }
    return "$rating · $turn"
}

private fun difficultyRating(level: Int): Int = 700 + level * 100

private fun capturesFor(game: ChessGameState, side: ChessSide): List<com.lokeachess.core.rust.ChessPieceModel> =
    if (side == ChessSide.WHITE) game.capturedByWhite else game.capturedByBlack

private fun pocketsFor(game: ChessGameState, side: ChessSide): List<com.lokeachess.core.rust.PocketPieceModel> =
    game.position.pockets.filter { it.side == side }

private fun clockText(clock: ClockSnapshot?, game: ChessGameState, side: ChessSide): String? {
    val config = clock?.config ?: game.clockConfig
    if (config.isUntimed) return null
    val remaining = when (side) {
        ChessSide.WHITE -> clock?.whiteRemainingMs ?: game.clock.whiteRemainingMs
        ChessSide.BLACK -> clock?.blackRemainingMs ?: game.clock.blackRemainingMs
    }
    return formatClock(remaining)
}

private fun isLowTime(clock: ClockSnapshot?, side: ChessSide): Boolean {
    if (clock == null || clock.config.isUntimed) return false
    val remaining = if (side == ChessSide.WHITE) clock.whiteRemainingMs else clock.blackRemainingMs
    return remaining in 1..30_000
}

private fun sideName(side: ChessSide): String = if (side == ChessSide.WHITE) "White" else "Black"

private fun sideInitial(side: ChessSide): String = if (side == ChessSide.WHITE) "W" else "B"

private fun drawReasonLabel(reason: ChessDrawReason?): String = when (reason) {
    ChessDrawReason.STALEMATE -> "Stalemate — no legal moves remain."
    ChessDrawReason.INSUFFICIENT_MATERIAL -> "Insufficient material to checkmate."
    ChessDrawReason.THREEFOLD_REPETITION -> "Threefold repetition."
    ChessDrawReason.FIVEFOLD_REPETITION -> "Fivefold repetition."
    ChessDrawReason.FIFTY_MOVE_RULE -> "Fifty-move rule."
    ChessDrawReason.SEVENTY_FIVE_MOVE_RULE -> "Seventy-five-move rule."
    ChessDrawReason.AGREEMENT -> "Draw agreed by both players."
    ChessDrawReason.VARIANT_DRAW -> "The variant's draw condition was reached."
    null -> "The game ended in a draw."
}

/** One premove reads "e2e4", a queue reads "e2e4, g1f3". */
private fun premoveSummary(queue: PremoveQueue): String {
    val moves = queue.moves.joinToString(", ") { "${it.fromSquare}${it.toSquare}" }
    return if (queue.size == 1) "Premove queued: $moves" else "Premoves queued: $moves"
}
