package com.lokeachess.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import com.lokeachess.core.chess.analysis.MoveClassification
import com.lokeachess.core.designsystem.theme.BoardColors
import com.lokeachess.core.designsystem.theme.BoardShape
import com.lokeachess.core.designsystem.theme.LocalBoardColors
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessPieceModel

/**
 * Interactive chessboard. Every square is its own accessible node; all game
 * state comes from the caller (the Rust-backed engine).
 */
@Composable
fun ChessBoard(
    pieces: List<BoardPieceModel>,
    onSquareClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    flipped: Boolean = false,
    selectedSquare: String? = null,
    legalDestinations: Set<String> = emptySet(),
    premoveOrigins: Set<String> = emptySet(),
    premoveTargets: Map<String, Int> = emptyMap(),
    lastMoveSquares: Set<String> = emptySet(),
    hintSquare: String? = null,
    hintTargetSquare: String? = null,
    checkSquare: String? = null,
    showCoordinates: Boolean = true,
    highlightLegalMoves: Boolean = true,
    enabled: Boolean = true,
    boardColors: BoardColors = LocalBoardColors.current,
    classificationBadges: Map<String, MoveClassification> = emptyMap(),
    arrows: List<BoardArrow> = emptyList(),
    circles: List<BoardCircle> = emptyList(),
    drawMode: Boolean = false,
    onDrawArrow: ((String, String) -> Unit)? = null,
    onDrawCircle: ((String) -> Unit)? = null,
    badgeSize: Dp = 20.dp,
    animatePieces: Boolean = true,
    explosionSquares: Set<String> = emptySet(),
    captureSquares: Set<String> = emptySet(),
    duckSquare: String? = null,
) {
    val orientation = if (flipped) "Black" else "White"
    var previousPieces by remember { mutableStateOf(pieces) }
    var translations by remember { mutableStateOf<List<PieceTranslation>>(emptyList()) }
    var fadingPieces by remember { mutableStateOf<List<FadingPiece>>(emptyList()) }
    val animationProgress = remember { Animatable(1f) }

    LaunchedEffect(pieces, animatePieces) {
        if (!animatePieces) {
            previousPieces = pieces
            translations = emptyList()
            fadingPieces = emptyList()
            return@LaunchedEffect
        }
        val (nextTranslations, nextFades) = preparePieceAnimations(previousPieces, pieces)
        previousPieces = pieces
        if (nextTranslations.isEmpty() && nextFades.isEmpty()) {
            translations = emptyList()
            fadingPieces = emptyList()
            return@LaunchedEffect
        }
        translations = nextTranslations
        fadingPieces = nextFades
        animationProgress.snapTo(0f)
        animationProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 200, easing = FastOutLinearInEasing),
        )
        translations = emptyList()
        fadingPieces = emptyList()
    }

    val hiddenSquares = remember(translations, fadingPieces) {
        if (translations.isEmpty() && fadingPieces.isEmpty()) {
            emptySet()
        } else {
            translations.mapTo(HashSet()) { it.toSquare }.apply { fadingPieces.forEach { add(it.square) } }
        }
    }
    val piecesBySquare = remember(pieces) { BoardGeometry.piecesBySquare(pieces) }
    val hintOverlayColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f)
    val hintBorderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.9f)
    val coordinateStyle = MaterialTheme.typography.labelSmall.let { base ->
        remember(base) { base.copy(fontSize = 9.sp) }
    }
    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .clip(BoardShape)
            .semantics { contentDescription = "Chessboard, $orientation at the bottom" },
    ) {
        val boardSide = if (maxWidth < maxHeight) maxWidth else maxHeight
        val indicators = boardColors.indicators
        val cell = boardSide / BoardGeometry.BOARD_SIDE
        Column(modifier = Modifier.fillMaxSize()) {
            repeat(BoardGeometry.BOARD_SIDE) { row ->
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    repeat(BoardGeometry.BOARD_SIDE) { column ->
                        val square = BoardGeometry.squareAtRenderPosition(row, column, flipped) ?: return@repeat
                        val coordinates = BoardGeometry.parseSquare(square)
                        val isLight = coordinates != null && (coordinates.first + coordinates.second) % 2 == 1
                        val piece = piecesBySquare[square]
                        val isSelected = square == selectedSquare
                        val isDestination = square in legalDestinations
                        val premoveOrder = premoveTargets[square]
                        val isPremoveOrigin = square in premoveOrigins && premoveOrder == null
                        val isPremoveTarget = premoveOrder != null
                        val isLastMove = square in lastMoveSquares
                        val isHint = square == hintSquare || square == hintTargetSquare
                        val isCheck = square == checkSquare
                        val isDuck = square == duckSquare

                        val squareColor = if (isLight) boardColors.lightSquare else boardColors.darkSquare
                        val overlayTarget = when {
                            isSelected -> boardColors.selection
                            isHint -> hintOverlayColor
                            isLastMove -> boardColors.lastMove
                            else -> Color.Transparent
                        }
                        val overlayColor by animateColorAsState(
                            targetValue = overlayTarget,
                            animationSpec = tween(durationMillis = 100),
                            label = "square-overlay",
                        )
                        // Indicators are chosen against what the user actually sees, so a
                        // highlight under a dot cannot swallow it.
                        val indicatorBackground = overlayColor.compositeOver(squareColor)

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(squareColor)
                                .background(overlayColor)
                                .clickable(
                                    enabled = enabled && !drawMode,
                                    onClickLabel = if (piece != null) {
                                        "Select ${pieceDisplayName(piece)} on $square"
                                    } else {
                                        "Play to $square"
                                    },
                                ) { onSquareClick(square) }
                                .semantics {
                                    contentDescription = buildString {
                                        append(square)
                                        if (piece != null) {
                                            append(", ")
                                            append(pieceDisplayName(piece))
                                        }
                                        if (isSelected) append(", selected")
                                        if (isDestination) append(", legal destination")
                                        if (isPremoveOrigin) append(", premove from here")
                                        if (isPremoveTarget) {
                                            append(", premove target")
                                            if (premoveTargets.size > 1) {
                                                append(" ")
                                                append(premoveOrder)
                                            }
                                        }
                                        if (isHint) append(", hint")
                                        if (isCheck) append(", in check")
                                        if (isDuck) append(", duck")
                                        classificationBadges[square]?.let {
                                            append(", ")
                                            append(classificationLabel(it))
                                        }
                                    }
                                },
                        ) {
                        if (isPremoveOrigin || isPremoveTarget) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        if (isPremoveTarget) {
                                            boardColors.premoveDestination
                                        } else {
                                            boardColors.premoveOrigin
                                        },
                                    ),
                            )
                        }
                        if (isPremoveTarget && premoveTargets.size > 1) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(boardColors.premoveBadge),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = premoveOrder.toString(),
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        if (isCheck) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .fillMaxSize(0.82f)
                                    .clip(CircleShape)
                                    .background(boardColors.checkGlow),
                            )
                        }
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .border(
                                        2.dp,
                                        indicators.selectionOn(indicatorBackground),
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        }
                        if (isHint) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .border(
                                        3.dp,
                                        hintBorderColor,
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        }
                        if (piece != null && square !in hiddenSquares) {
                            ChessPieceArt(
                                piece = piece,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(3.dp),
                            )
                        }
                        if (isDuck) {
                            DuckArt(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp),
                            )
                        }
                        if (highlightLegalMoves && isDestination) {
                            if (piece != null) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .fillMaxSize(0.82f)
                                        .border(
                                            3.dp,
                                            indicators.captureOn(indicatorBackground),
                                            CircleShape,
                                        ),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .fillMaxSize(0.28f)
                                        .clip(CircleShape)
                                        .background(indicators.legalOn(indicatorBackground)),
                                )
                            }
                        }
                        if (showCoordinates && column == 0) {
                            Text(
                                text = "${(coordinates?.second ?: 0) + 1}",
                                style = coordinateStyle,
                                color = if (isLight) boardColors.coordinateOnLight else boardColors.coordinateOnDark,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 2.dp, top = 1.dp),
                            )
                        }
                        if (showCoordinates && row == BoardGeometry.BOARD_SIDE - 1) {
                            Text(
                                text = "${('a' + (coordinates?.first ?: 0))}",
                                style = coordinateStyle,
                                color = if (isLight) boardColors.coordinateOnLight else boardColors.coordinateOnDark,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 2.dp, bottom = 1.dp),
                                textAlign = TextAlign.End,
                            )
                        }
                        classificationBadges[square]?.let { classification ->
                            ClassificationBadge(
                                classification = classification,
                                size = badgeSize,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp),
                            )
                        }
                        }
                    }
                }
            }
        }

        translations.forEach { translation ->
            val from = BoardGeometry.renderPosition(translation.fromSquare, flipped) ?: return@forEach
            val to = BoardGeometry.renderPosition(translation.toSquare, flipped) ?: return@forEach
            ChessPieceArt(
                piece = translation.piece.piece,
                // The animation value is read while placing, not while composing, so a
                // sliding piece does not recompose the whole board on every frame.
                modifier = Modifier
                    .offset {
                        val progress = animationProgress.value
                        IntOffset(
                            (cell * (from.second + 0.5f + (to.second - from.second) * progress) - cell / 2f)
                                .roundToPx(),
                            (cell * (from.first + 0.5f + (to.first - from.first) * progress) - cell / 2f)
                                .roundToPx(),
                        )
                    }
                    .size(cell)
                    .padding(3.dp),
            )
        }
        fadingPieces.forEach { fading ->
            val position = BoardGeometry.renderPosition(fading.square, flipped) ?: return@forEach
            ChessPieceArt(
                piece = fading.piece.piece,
                modifier = Modifier
                    .offset(
                        x = cell * (position.second + 0.5f) - cell / 2f,
                        y = cell * (position.first + 0.5f) - cell / 2f,
                    )
                    .size(cell)
                    .padding(3.dp)
                    .graphicsLayer { alpha = (1f - animationProgress.value).coerceIn(0f, 1f) },
            )
        }

        if (explosionSquares.isNotEmpty()) {
            AtomicExplosionOverlay(
                squares = explosionSquares,
                flipped = flipped,
                modifier = Modifier.matchParentSize(),
            )
        }

        if (captureSquares.isNotEmpty()) {
            CapturePulseOverlay(
                squares = captureSquares,
                flipped = flipped,
                modifier = Modifier.matchParentSize(),
            )
        }

        if (arrows.isNotEmpty() || circles.isNotEmpty()) {
            BoardAnnotationsOverlay(
                arrows = arrows,
                circles = circles,
                flipped = flipped,
                modifier = Modifier.matchParentSize(),
            )
        }

        if (drawMode && (onDrawArrow != null || onDrawCircle != null)) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(drawMode, flipped) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val startSquare = squareAt(down.position, size.width, flipped)
                            var currentSquare = startSquare
                            var dragged = false
                            var change = down
                            while (change.pressed) {
                                val event = awaitPointerEvent()
                                change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.positionChanged()) {
                                    dragged = true
                                    currentSquare = squareAt(change.position, size.width, flipped)
                                    change.consume()
                                }
                            }
                            if (startSquare != null) {
                                if (dragged && currentSquare != null && currentSquare != startSquare) {
                                    onDrawArrow?.invoke(startSquare, currentSquare)
                                } else {
                                    onDrawCircle?.invoke(startSquare)
                                }
                            }
                        }
                    },
            )
        }
    }
}

private fun squareAt(position: Offset, boardSize: Int, flipped: Boolean): String? {
    if (boardSize <= 0) return null
    val cell = boardSize / BoardGeometry.BOARD_SIDE.toFloat()
    val column = (position.x / cell).toInt().coerceIn(0, BoardGeometry.BOARD_SIDE - 1)
    val row = (position.y / cell).toInt().coerceIn(0, BoardGeometry.BOARD_SIDE - 1)
    return BoardGeometry.squareAtRenderPosition(row, column, flipped)
}

internal data class PieceTranslation(
    val piece: BoardPieceModel,
    val fromSquare: String,
    val toSquare: String,
)

internal data class FadingPiece(
    val piece: BoardPieceModel,
    val square: String,
)

internal fun preparePieceAnimations(
    oldPieces: List<BoardPieceModel>,
    newPieces: List<BoardPieceModel>,
): Pair<List<PieceTranslation>, List<FadingPiece>> {
    val oldBySquare = oldPieces.associateBy { it.square }
    val newBySquare = newPieces.associateBy { it.square }
    val availableOld = oldBySquare
        .filter { (square, piece) -> newBySquare[square]?.samePiece(piece) != true }
        .toMutableMap()
    val translations = mutableListOf<PieceTranslation>()

    newBySquare.forEach { (square, piece) ->
        if (oldBySquare[square]?.samePiece(piece) == true) return@forEach
        val candidate = availableOld.entries
            .filter { it.value.samePiece(piece) }
            .minByOrNull { (fromSquare, _) ->
                val from = BoardGeometry.parseSquare(fromSquare)
                val to = BoardGeometry.parseSquare(square)
                if (from == null || to == null) Int.MAX_VALUE
                else {
                    val fileDelta = from.first - to.first
                    val rankDelta = from.second - to.second
                    fileDelta * fileDelta + rankDelta * rankDelta
                }
            }
        if (candidate != null) {
            availableOld.remove(candidate.key)
            translations += PieceTranslation(piece = piece, fromSquare = candidate.key, toSquare = square)
        }
    }

    val fades = availableOld.map { (square, piece) -> FadingPiece(piece = piece, square = square) }
    return translations to fades
}

private fun BoardPieceModel.samePiece(other: BoardPieceModel): Boolean =
    piece.side == other.piece.side && piece.role == other.piece.role

@Composable
private fun AtomicExplosionOverlay(
    squares: Set<String>,
    flipped: Boolean,
    modifier: Modifier = Modifier,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(squares) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 600))
    }
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val boardSize = size.minDimension
        val cell = boardSize / BoardGeometry.BOARD_SIDE
        val t = progress.value
        if (t >= 1f) return@Canvas
        squares.forEach { square ->
            val center = BoardGeometry.squareCenter(square, flipped, boardSize) ?: return@forEach
            val maxRadius = cell * 0.75f
            val flash = (t / 0.3f).coerceIn(0f, 1f)
            if (t < 0.3f) {
                drawCircle(
                    color = Color(1f, 1f, 0.82f, (1f - flash) * 0.88f),
                    radius = maxRadius * 0.55f * flash,
                    center = center,
                )
            }
            val fire = (1f - t * 1.65f).coerceIn(0f, 1f)
            if (fire > 0f) {
                val radius = maxRadius * 0.75f * easeOut(t * 1.8f)
                drawCircle(Color(1f, 0.27f, 0f, fire * 0.88f), radius, center)
                drawCircle(Color(1f, 0.84f, 0f, fire * 0.78f), radius * 0.52f, center)
            }
            val ring = (0.70f - t * 0.90f).coerceIn(0f, 1f)
            if (ring > 0f) {
                drawCircle(
                    color = Color(1f, 0.41f, 0f, ring),
                    radius = maxRadius * 0.96f * t,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = maxRadius * 0.15f * (1f - t * 0.6f),
                    ),
                )
            }
            repeat(12) { index ->
                val angle = index * (Math.PI / 6.0)
                val speed = 0.55f + (index % 4) * 0.13f
                val delay = (index % 4) * 0.04f
                val particleT = ((t - delay) / (1f - delay)).coerceIn(0f, 1f)
                if (particleT <= 0f) return@repeat
                val distance = maxRadius * speed * easeOut(particleT)
                val particleRadius = maxRadius * 0.11f * (1f - particleT * 0.45f)
                val color = when (index % 4) {
                    0 -> Color(1f, 0.24f, 0f)
                    1 -> Color(1f, 0.76f, 0f)
                    2 -> Color(1f, 0.49f, 0.08f)
                    else -> Color(0.84f, 0.12f, 0f)
                }
                drawCircle(
                    color = color.copy(alpha = 1f - particleT),
                    radius = particleRadius,
                    center = Offset(
                        x = center.x + cos(angle).toFloat() * distance,
                        y = center.y + sin(angle).toFloat() * distance,
                    ),
                )
            }
        }
    }
}

private fun easeOut(value: Float): Float = 1f - (1f - value.coerceIn(0f, 1f)) * (1f - value.coerceIn(0f, 1f))

@Composable
private fun CapturePulseOverlay(
    squares: Set<String>,
    flipped: Boolean,
    modifier: Modifier = Modifier,
) {
    val progress = remember { Animatable(0f) }
    val color = MaterialTheme.colorScheme.primary
    LaunchedEffect(squares) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 450))
    }
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val boardSize = size.minDimension
        val cell = boardSize / BoardGeometry.BOARD_SIDE
        val t = progress.value
        if (t >= 1f) return@Canvas
        val alpha = (1f - t).coerceIn(0f, 1f)
        squares.forEach { square ->
            val center = BoardGeometry.squareCenter(square, flipped, boardSize) ?: return@forEach
            drawCircle(
                color = color.copy(alpha = alpha * 0.65f),
                radius = cell * (0.25f + 0.3f * easeOut(t)),
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = cell * 0.06f),
            )
        }
    }
}

/**
 * Decorative board crop used by the home hero, puzzle strip and theme preview.
 * It renders real positions supplied by the caller.
 */
@Composable
fun MiniBoard(
    pieces: List<BoardPieceModel>,
    modifier: Modifier = Modifier,
    squares: Int = 4,
    flipped: Boolean = false,
    boardColors: BoardColors = LocalBoardColors.current,
) {
    Column(modifier = modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small)) {
        repeat(squares) { row ->
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                repeat(squares) { column ->
                    val square = BoardGeometry.squareAtRenderPosition(row, column, flipped)
                    val coordinates = square?.let(BoardGeometry::parseSquare)
                    val isLight = coordinates != null && (coordinates.first + coordinates.second) % 2 == 1
                    val piece: ChessPieceModel? = square?.let { BoardGeometry.pieceAt(pieces, it) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (isLight) boardColors.lightSquare else boardColors.darkSquare),
                    ) {
                        if (piece != null) {
                            ChessPieceArt(
                                piece = piece,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
