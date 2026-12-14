package com.lokeachess.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
) {
    val orientation = if (flipped) "Black" else "White"
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(BoardShape)
            .semantics { contentDescription = "Chessboard, $orientation at the bottom" },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            repeat(BoardGeometry.BOARD_SIDE) { row ->
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    repeat(BoardGeometry.BOARD_SIDE) { column ->
                        val square = BoardGeometry.squareAtRenderPosition(row, column, flipped) ?: return@repeat
                        val coordinates = BoardGeometry.parseSquare(square)
                        val isLight = coordinates != null && (coordinates.first + coordinates.second) % 2 == 1
                        val piece = BoardGeometry.pieceAt(pieces, square)
                        val isSelected = square == selectedSquare
                        val isDestination = square in legalDestinations
                        val isLastMove = square in lastMoveSquares
                        val isHint = square == hintSquare || square == hintTargetSquare
                        val isCheck = square == checkSquare

                        val squareColor = if (isLight) boardColors.lightSquare else boardColors.darkSquare
                        val overlayTarget = when {
                            isSelected -> boardColors.selection
                            isHint -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f)
                            isLastMove -> boardColors.lastMove
                            else -> Color.Transparent
                        }
                        val overlayColor by animateColorAsState(
                            targetValue = overlayTarget,
                            animationSpec = tween(durationMillis = 100),
                            label = "square-overlay",
                        )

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
                                        if (isHint) append(", hint")
                                        if (isCheck) append(", in check")
                                        classificationBadges[square]?.let {
                                            append(", ")
                                            append(classificationLabel(it))
                                        }
                                    }
                                },
                        ) {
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
                                        boardColors.selection.copy(alpha = 1f),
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
                                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.9f),
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        }
                        if (piece != null) {
                            ChessPieceArt(
                                piece = piece,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(3.dp),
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
                                            boardColors.legalDestination.copy(alpha = 0.9f),
                                            CircleShape,
                                        ),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .fillMaxSize(0.28f)
                                        .clip(CircleShape)
                                        .background(boardColors.legalDestination),
                                )
                            }
                        }
                        if (showCoordinates && column == 0) {
                            Text(
                                text = "${(coordinates?.second ?: 0) + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = if (isLight) boardColors.coordinateOnLight else boardColors.coordinateOnDark,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 2.dp, top = 1.dp),
                            )
                        }
                        if (showCoordinates && row == BoardGeometry.BOARD_SIDE - 1) {
                            Text(
                                text = "${('a' + (coordinates?.first ?: 0))}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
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
