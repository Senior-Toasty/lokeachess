package com.lokeachess.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val DuckBody = Color(0xFFF3C74F)
private val DuckShade = Color(0xFFD9A62E)
private val DuckOutline = Color(0xFF7A5A12)
private val DuckBeak = Color(0xFFE07A1F)
private val DuckEye = Color(0xFF241A05)

/**
 * The duck that Duck Chess places after every move. Drawn here with plain shapes so the
 * app owns the artwork and it scales cleanly from the board to the variant picker.
 */
@Composable
fun DuckArt(
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
) {
    val description = "Duck"
    Box(
        modifier = modifier.semantics { contentDescription = description },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val unit = size.minDimension / 100f
            val outline = Stroke(width = 2.4f * unit)
            val bodyColor = DuckBody.copy(alpha = alpha)
            val shadeColor = DuckShade.copy(alpha = alpha)
            val outlineColor = DuckOutline.copy(alpha = alpha)
            val beakColor = DuckBeak.copy(alpha = alpha)
            val eyeColor = DuckEye.copy(alpha = alpha)

            fun p(x: Float, y: Float) = Offset(x * unit, y * unit)

            // Tail.
            val tail = Path().apply {
                moveTo(8f * unit, 44f * unit)
                lineTo(26f * unit, 42f * unit)
                lineTo(20f * unit, 58f * unit)
                close()
            }
            drawPath(tail, bodyColor)
            drawPath(tail, outlineColor, style = outline)

            // Body.
            drawOval(
                color = bodyColor,
                topLeft = p(14f, 36f),
                size = Size(66f * unit, 46f * unit),
            )
            drawOval(
                color = outlineColor,
                topLeft = p(14f, 36f),
                size = Size(66f * unit, 46f * unit),
                style = outline,
            )

            // Wing.
            val wing = Path().apply {
                moveTo(28f * unit, 52f * unit)
                cubicTo(40f * unit, 44f * unit, 58f * unit, 46f * unit, 60f * unit, 60f * unit)
                cubicTo(50f * unit, 70f * unit, 34f * unit, 68f * unit, 28f * unit, 52f * unit)
                close()
            }
            drawPath(wing, shadeColor)
            drawPath(wing, outlineColor, style = Stroke(width = 1.8f * unit))

            // Neck.
            val neck = Path().apply {
                moveTo(52f * unit, 40f * unit)
                lineTo(60f * unit, 12f * unit)
                lineTo(78f * unit, 16f * unit)
                lineTo(74f * unit, 44f * unit)
                close()
            }
            drawPath(neck, bodyColor)
            drawPath(neck, outlineColor, style = outline)

            // Head.
            drawCircle(color = bodyColor, radius = 15f * unit, center = p(66f, 18f))
            drawCircle(color = outlineColor, radius = 15f * unit, center = p(66f, 18f), style = outline)

            // Beak.
            val beak = Path().apply {
                moveTo(78f * unit, 14f * unit)
                lineTo(96f * unit, 19f * unit)
                lineTo(78f * unit, 26f * unit)
                close()
            }
            drawPath(beak, beakColor)
            drawPath(beak, outlineColor, style = Stroke(width = 1.6f * unit))

            // Eye.
            drawCircle(color = eyeColor, radius = 2.6f * unit, center = p(71f, 14f))

            // Water line under the body.
            drawOval(
                color = outlineColor.copy(alpha = 0.35f * alpha),
                topLeft = p(16f, 76f),
                size = Size(62f * unit, 8f * unit),
            )
        }
    }
}

/** Duck Chess uses the app's own duck artwork instead of a font glyph. */
@Composable
fun DuckVariantIcon(
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fontSize: Int = 24,
) {
    val described = if (contentDescription == null) {
        modifier
    } else {
        modifier.semantics { this.contentDescription = contentDescription }
    }
    DuckArt(modifier = described.size(fontSize.dp))
}
