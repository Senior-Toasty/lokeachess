package com.lokeachess.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lokeachess.core.chess.analysis.MoveClassification

/**
 * Semantic badge colours. These are deliberately fixed across themes so a
 * blunder remains recognisable, while the rim and typography stay theme-aware.
 */
object ClassificationColors {
    val Book = Color(0xFFB08968)
    val Brilliant = Color(0xFF0F8B8D)
    val Great = Color(0xFF2563EB)
    val Best = Color(0xFF15803D)
    val Miss = Color(0xFFDC2626)
    val Blunder = Color(0xFF991B1B)
    val Mistake = Color(0xFFEA580C)
    val Inaccuracy = Color(0xFFB45309)
    val Excellent = Color(0xFF16A34A)
    val Good = Color(0xFF4D7C0F)
    val Rim = Color(0xFFF8FAF7)
    val Symbol = Color.White

    fun of(classification: MoveClassification): Color = when (classification) {
        MoveClassification.BOOK -> Book
        MoveClassification.BRILLIANT -> Brilliant
        MoveClassification.GREAT -> Great
        MoveClassification.BEST -> Best
        MoveClassification.MISS -> Miss
        MoveClassification.BLUNDER -> Blunder
        MoveClassification.MISTAKE -> Mistake
        MoveClassification.INACCURACY -> Inaccuracy
        MoveClassification.EXCELLENT -> Excellent
        MoveClassification.GOOD -> Good
    }
}

fun classificationLabel(classification: MoveClassification): String = when (classification) {
    MoveClassification.BOOK -> "Book"
    MoveClassification.BRILLIANT -> "Brilliant"
    MoveClassification.GREAT -> "Great"
    MoveClassification.BEST -> "Best"
    MoveClassification.MISS -> "Miss"
    MoveClassification.BLUNDER -> "Blunder"
    MoveClassification.MISTAKE -> "Mistake"
    MoveClassification.INACCURACY -> "Inaccuracy"
    MoveClassification.EXCELLENT -> "Excellent"
    MoveClassification.GOOD -> "Good"
}

fun classificationSymbol(classification: MoveClassification): String = when (classification) {
    MoveClassification.BOOK -> "book"
    MoveClassification.BRILLIANT -> "!!"
    MoveClassification.GREAT -> "!"
    MoveClassification.BEST -> "star"
    MoveClassification.MISS -> "x"
    MoveClassification.BLUNDER -> "??"
    MoveClassification.MISTAKE -> "?"
    MoveClassification.INACCURACY -> "?!"
    MoveClassification.EXCELLENT -> "thumb"
    MoveClassification.GOOD -> "check"
}

@Composable
fun ClassificationBadge(
    classification: MoveClassification,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    val container = ClassificationColors.of(classification)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(container)
            .border(1.dp, ClassificationColors.Rim.copy(alpha = 0.9f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when (classification) {
            MoveClassification.BOOK -> BookSymbol()
            MoveClassification.BEST -> StarSymbol()
            MoveClassification.MISS -> CrossSymbol()
            MoveClassification.EXCELLENT -> ThumbsUpSymbol()
            MoveClassification.GOOD -> CheckSymbol()
            else -> Text(
                text = classificationSymbol(classification),
                color = ClassificationColors.Symbol,
                fontSize = if (size >= 18.dp) 9.sp else 7.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BookSymbol() {
    Canvas(modifier = Modifier.size(11.dp)) {
        val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round)
        val half = size.width / 2f
        val top = size.height * 0.18f
        val bottom = size.height * 0.84f
        drawLine(ClassificationColors.Symbol, Offset(half, top), Offset(half, bottom), stroke.width, StrokeCap.Round)
        drawLine(ClassificationColors.Symbol, Offset(size.width * 0.18f, top), Offset(half, top + size.height * 0.10f), stroke.width, StrokeCap.Round)
        drawLine(ClassificationColors.Symbol, Offset(size.width * 0.82f, top), Offset(half, top + size.height * 0.10f), stroke.width, StrokeCap.Round)
        drawLine(ClassificationColors.Symbol, Offset(size.width * 0.18f, top), Offset(size.width * 0.18f, bottom), stroke.width, StrokeCap.Round)
        drawLine(ClassificationColors.Symbol, Offset(size.width * 0.82f, top), Offset(size.width * 0.82f, bottom), stroke.width, StrokeCap.Round)
        drawLine(ClassificationColors.Symbol, Offset(size.width * 0.18f, bottom), Offset(half, bottom - size.height * 0.08f), stroke.width, StrokeCap.Round)
        drawLine(ClassificationColors.Symbol, Offset(size.width * 0.82f, bottom), Offset(half, bottom - size.height * 0.08f), stroke.width, StrokeCap.Round)
    }
}

@Composable
private fun StarSymbol() {
    Canvas(modifier = Modifier.size(11.dp)) {
        val path = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outer = size.minDimension * 0.46f
        val inner = outer * 0.44f
        repeat(10) { index ->
            val radius = if (index % 2 == 0) outer else inner
            val angle = Math.toRadians(-90.0 + index * 36.0)
            val x = cx + (radius * kotlin.math.cos(angle)).toFloat()
            val y = cy + (radius * kotlin.math.sin(angle)).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, ClassificationColors.Symbol)
    }
}

@Composable
private fun CrossSymbol() {
    Canvas(modifier = Modifier.size(11.dp)) {
        val stroke = size.minDimension * 0.14f
        val inset = size.minDimension * 0.22f
        drawLine(
            ClassificationColors.Symbol,
            Offset(inset, inset),
            Offset(size.width - inset, size.height - inset),
            stroke,
            StrokeCap.Round,
        )
        drawLine(
            ClassificationColors.Symbol,
            Offset(size.width - inset, inset),
            Offset(inset, size.height - inset),
            stroke,
            StrokeCap.Round,
        )
    }
}

@Composable
private fun CheckSymbol() {
    Canvas(modifier = Modifier.size(11.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.54f)
            lineTo(size.width * 0.42f, size.height * 0.80f)
            lineTo(size.width * 0.86f, size.height * 0.24f)
        }
        drawPath(
            path,
            ClassificationColors.Symbol,
            style = Stroke(width = size.minDimension * 0.15f, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun ThumbsUpSymbol() {
    Canvas(modifier = Modifier.size(11.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.44f)
            lineTo(size.width * 0.36f, size.height * 0.44f)
            lineTo(size.width * 0.48f, size.height * 0.18f)
            cubicTo(
                size.width * 0.50f,
                size.height * 0.10f,
                size.width * 0.62f,
                size.height * 0.10f,
                size.width * 0.62f,
                size.height * 0.22f,
            )
            lineTo(size.width * 0.58f, size.height * 0.40f)
            lineTo(size.width * 0.84f, size.height * 0.40f)
            lineTo(size.width * 0.78f, size.height * 0.82f)
            lineTo(size.width * 0.36f, size.height * 0.82f)
            close()
        }
        drawPath(path, ClassificationColors.Symbol)
        drawRect(
            color = ClassificationColors.Symbol,
            topLeft = Offset(size.width * 0.10f, size.height * 0.46f),
            size = Size(size.width * 0.12f, size.height * 0.36f),
        )
    }
}
