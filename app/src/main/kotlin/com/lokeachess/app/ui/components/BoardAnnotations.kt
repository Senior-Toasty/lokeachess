package com.lokeachess.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lichess board shapes. Colours follow lichess's draw-shape palette and use
 * its translucent alpha convention; [scale] is 1 for a full-size shape.
 */
data class BoardArrow(
    val from: String,
    val to: String,
    val color: Color,
    val scale: Float = 1f,
    val alpha: Float = 0.67f,
)

data class BoardCircle(
    val square: String,
    val color: Color,
    val scale: Float = 1f,
    val alpha: Float = 0.67f,
)

object LichessShapeColors {
    val Green = Color(0xFF15781B)
    val Red = Color(0xFF882020)
    val Blue = Color(0xFF003088)
    val Yellow = Color(0xFFE68F00)
    val Palette = listOf(Green, Red, Blue, Yellow)

    fun next(index: Int): Color = Palette[index.mod(Palette.size)]
}

data class ArrowGeometry(
    val start: Offset,
    val end: Offset,
    val head: List<Offset>,
    val width: Float,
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
    scale: Float = 1f,
): ArrowGeometry? {
    val fromCenter = squareCenter(from, flipped, boardSize) ?: return null
    val end = squareCenter(to, flipped, boardSize) ?: return null
    val cell = boardSize / BOARD_SIDE
    val angle = atan2(end.y - fromCenter.y, end.x - fromCenter.x)

    // lichess-org/flutter-chessground: shorten the start by one third of a
    // square, use a quarter-square shaft and a 0.48-square head.
    val margin = cell / 3f
    val start = Offset(
        x = fromCenter.x + margin * cos(angle),
        y = fromCenter.y + margin * sin(angle),
    )
    val headLength = scale * cell * 0.48f
    val halfAngle = (PI / 5.0).toFloat()
    val left = Offset(
        x = end.x - headLength * cos(angle - halfAngle),
        y = end.y - headLength * sin(angle - halfAngle),
    )
    val right = Offset(
        x = end.x - headLength * cos(angle + halfAngle),
        y = end.y - headLength * sin(angle + halfAngle),
    )
    val shaftLength = headLength * sin(((PI - 2.0 * (PI / 5.0)) / 2.0).toFloat())
    val shaftEnd = Offset(
        x = end.x - shaftLength * cos(angle),
        y = end.y - shaftLength * sin(angle),
    )
    return ArrowGeometry(
        start = start,
        end = shaftEnd,
        head = listOf(end, left, right),
        width = scale * cell / 4f,
    )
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
            val strokeWidth = circle.scale * cell / 16f
            drawCircle(
                color = circle.color.copy(alpha = circle.alpha),
                radius = cell / 2f - strokeWidth / 2f,
                center = center,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
        arrows.forEach { arrow ->
            val geometry = BoardGeometry.arrowGeometry(
                from = arrow.from,
                to = arrow.to,
                flipped = flipped,
                boardSize = boardSize,
                scale = arrow.scale,
            ) ?: return@forEach
            val color = arrow.color.copy(alpha = arrow.alpha)
            drawLine(
                color = color,
                start = geometry.start,
                end = geometry.end,
                strokeWidth = geometry.width,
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
