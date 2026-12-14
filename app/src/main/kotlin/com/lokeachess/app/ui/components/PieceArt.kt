package com.lokeachess.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import com.lokeachess.app.data.PieceStyle
import com.lokeachess.core.designsystem.theme.LocalBoardColors
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide

/**
 * Geometric piece paths from the Stitch reference, expressed in a 24 x 24 viewBox.
 */
object PiecePaths {
    const val VIEW_BOX = 24f

    private val pathData: Map<ChessPieceRole, String> = mapOf(
        ChessPieceRole.KING to
            "M12 3v3m-2-1h4M8 9c0-2 1.8-3 4-3s4 1 4 3c0 1.6-1 2.6-2 3.5l1 4.5H9l1-4.5C9 11.6 8 10.6 8 9zm-1 9h10v2H7v-2z",
        ChessPieceRole.QUEEN to
            "M5 17h14l1-8-4 3-4-6-4 6-4-3 1 8zm1 2h12v2H6v-2z",
        ChessPieceRole.ROOK to
            "M7 5h2v2h2V5h2v2h2V5h2v4l-1 1v7H8v-7L7 9V5zm0 14h10v2H7v-2z",
        ChessPieceRole.BISHOP to
            "M12 3a1.5 1.5 0 110 3 1.5 1.5 0 010-3zm-3 8c0-2.5 1.5-4.5 3-5 1.5.5 3 2.5 3 5 0 1.8-.8 3-1.5 3.8l.5 2.2H10l.5-2.2C9.8 14 9 12.8 9 11zm-2 8h10v2H7v-2z",
        ChessPieceRole.KNIGHT to
            "M8 19h9v2H8v-2zm1-2l1-5-3-1 1-4 4-3 3 1 2 3-1 4-2 1 1 4H9z",
        ChessPieceRole.PAWN to
            "M12 5a2.5 2.5 0 110 5 2.5 2.5 0 010-5zm-2 6h4l1.5 6h-7L10 11zm-2 8h8v2H8v-2z",
    )

    fun path(role: ChessPieceRole): Path = PathParser().parsePathString(pathData.getValue(role)).toPath()
}

data class PiecePaint(
    val fill: Color,
    val outline: Color,
    val strokeWidth: Float,
    val shadow: Color?,
)

/**
 * Every piece style is tinted from the active Material theme so the board stays
 * visually part of the selected palette instead of looking like a separate skin.
 * Side colours stay anchored to light/dark board bases so themes can never invert
 * white and black pieces.
 */
@Composable
fun piecePaint(piece: ChessPieceModel, style: PieceStyle): PiecePaint {
    val board = LocalBoardColors.current
    val scheme = MaterialTheme.colorScheme
    val isWhite = piece.side == ChessSide.WHITE
    val primary = scheme.primary
    val secondary = scheme.secondary
    val lightFill = board.whitePieceFill
    val darkFill = board.blackPieceFill
    val lightOutline = board.pieceOutline
    val darkOutline = board.blackPieceOutline
    return when (style) {
        PieceStyle.MINIMAL -> PiecePaint(
            fill = if (isWhite) lightFill else darkFill,
            outline = if (isWhite) {
                tint(lightOutline, primary, 0.3f)
            } else {
                tint(darkOutline, secondary, 0.3f)
            },
            strokeWidth = 1.25f,
            shadow = null,
        )

        PieceStyle.CLASSIC_WOOD -> PiecePaint(
            fill = if (isWhite) {
                tint(Color(0xFFF4E3C1), primary, 0.18f)
            } else {
                tint(Color(0xFF4A2F1B), secondary, 0.22f)
            },
            outline = if (isWhite) {
                tint(Color(0xFF6B4A2A), primary, 0.36f)
            } else {
                tint(Color(0xFF2A1809), secondary, 0.34f)
            },
            strokeWidth = 1.4f,
            shadow = Color(0x33000000),
        )

        PieceStyle.PLAYFUL_NEO -> PiecePaint(
            fill = if (isWhite) {
                tint(lightFill, primary, 0.22f)
            } else {
                tint(darkFill, secondary, 0.3f)
            },
            outline = if (isWhite) {
                tint(lightOutline, primary, 0.4f)
            } else {
                tint(darkOutline, secondary, 0.4f)
            },
            strokeWidth = 1.9f,
            shadow = null,
        )

        PieceStyle.TOURNAMENT -> PiecePaint(
            fill = if (isWhite) {
                tint(lightFill, primary, 0.1f)
            } else {
                tint(darkFill, primary, 0.18f)
            },
            outline = if (isWhite) {
                tint(lightOutline, primary, 0.28f)
            } else {
                tint(darkOutline, secondary, 0.28f)
            },
            strokeWidth = 1.1f,
            shadow = Color(0x22000000),
        )

        PieceStyle.SLATE -> PiecePaint(
            fill = if (isWhite) {
                tint(lightFill, primary, 0.12f)
            } else {
                tint(darkFill, secondary, 0.16f)
            },
            outline = if (isWhite) {
                tint(lightOutline, primary, 0.35f)
            } else {
                tint(darkOutline, secondary, 0.35f)
            },
            strokeWidth = 1.0f,
            shadow = null,
        )

        PieceStyle.HIGH_CONTRAST -> PiecePaint(
            fill = if (isWhite) Color.White else Color.Black,
            outline = if (isWhite) Color.Black else Color.White,
            strokeWidth = 2.4f,
            shadow = null,
        )
    }
}

private fun tint(base: Color, accent: Color, amount: Float): Color =
    lerp(base, accent, amount.coerceIn(0f, 1f))

@Composable
fun ChessPieceArt(
    piece: ChessPieceModel,
    style: PieceStyle,
    modifier: Modifier = Modifier,
    fillOverride: Color? = null,
) {
    val path = remember(piece.role) { PiecePaths.path(piece.role) }
    val paint = piecePaint(piece, style)
    val fill = fillOverride ?: paint.fill
    Canvas(modifier = modifier) {
        val scale = size.minDimension / PiecePaths.VIEW_BOX
        withTransform({
            translate(left = (size.width - PiecePaths.VIEW_BOX * scale) / 2f)
            scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
        }) {
            if (paint.shadow != null) {
                withTransform({ translate(left = 0.7f, top = 0.7f) }) {
                    drawPath(path = path, color = paint.shadow, style = androidx.compose.ui.graphics.drawscope.Fill)
                }
            }
            drawPath(path = path, color = fill, style = androidx.compose.ui.graphics.drawscope.Fill)
            drawPath(
                path = path,
                color = paint.outline,
                style = Stroke(
                    width = paint.strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}
