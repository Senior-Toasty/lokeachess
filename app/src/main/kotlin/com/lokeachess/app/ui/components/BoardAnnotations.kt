package com.lokeachess.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class BoardArrow(
    val from: String,
    val to: String,
    val color: Color,
    val widthDp: Float = 3f,
    val alpha: Float = 1f,
)

data class BoardCircle(
    val square: String,
    val color: Color,
    val widthDp: Float = 3f,
    val alpha: Float = 1f,
)

data class ArrowGeometry(
    val start: Offset,
    val end: Offset,
    val head: List<Offset>,
)

fun BoardGeometry.squareCenter(
    square: String,
    flipped: Boolean,
    boardSize: Float,
): Offset? {
    val (row, column) = renderPosition(square, flipped) ?: return null
    val cell = boardSize / BOARD_SIDE
    return Offset(
        x = (column + 0.5f) * cell,
        y = (row + 0.5f) * cell,
    )
}

fun BoardGeometry.arrowGeometry(
    from: String,
    to: String,
    flipped: Boolean,
    boardSize: Float,
    headLengthFraction: Float = 0.30f,
): ArrowGeometry? {
    val start = squareCenter(from, flipped, boardSize) ?: return null
    val end = squareCenter(to, flipped, boardSize) ?: return null
    val cell = boardSize / BOARD_SIDE
    val headLength = (cell * headLengthFraction).coerceAtLeast(1f)
    val angle = atan2(end.y - start.y, end.x - start.x)
    val headWidth = headLength * 0.55f
    val left = Offset(
        x = end.x - headLength * cos(angle) + headWidth * sin(angle),
        y = end.y - headLength * sin(angle) - headWidth * cos(angle),
    )
    val right = Offset(
        x = end.x - headLength * cos(angle) - headWidth * sin(angle),
        y = end.y - headLength * sin(angle) + headWidth * cos(angle),
    )
    return ArrowGeometry(start = start, end = end, head = listOf(end, left, right))
}

@Composable
fun BoardAnnotationsOverlay(
    arrows: List<BoardArrow>,
    circles: List<BoardCircle>,
    flipped: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val boardSize = size.minDimension
        val cell = boardSize / BoardGeometry.BOARD_SIDE
        circles.forEach { circle ->
            val center = BoardGeometry.squareCenter(circle.square, flipped, boardSize) ?: return@forEach
            drawCircle(
                color = circle.color.copy(alpha = circle.alpha),
                radius = cell * 0.42f,
                center = center,
                style = Stroke(width = circle.widthDp.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        arrows.forEach { arrow ->
            val geometry = BoardGeometry.arrowGeometry(arrow.from, arrow.to, flipped, boardSize)
                ?: return@forEach
            val color = arrow.color.copy(alpha = arrow.alpha)
            val width = arrow.widthDp.dp.toPx()
            drawLine(
                color = color,
                start = geometry.start,
                end = geometry.end,
                strokeWidth = width,
                cap = StrokeCap.Round,
            )
            val path = Path().apply {
                moveTo(geometry.head[0].x, geometry.head[0].y)
                lineTo(geometry.head[1].x, geometry.head[1].y)
                lineTo(geometry.head[2].x, geometry.head[2].y)
                close()
            }
            drawPath(path, color)
        }
    }
}
