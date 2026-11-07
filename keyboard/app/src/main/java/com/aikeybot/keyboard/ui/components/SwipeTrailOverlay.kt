package com.aikeybot.keyboard.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aikeybot.keyboard.swipe.SwipeTrailState

/**
 * Прозрачный след пальца во время свайпа — как в Gboard.
 *
 * Рисуем две линии: широкий полупрозрачный «ореол» и тонкую основную — так трек
 * читается и на светлой, и на тёмной теме, но не спорит с буквами клавиш.
 * Слой не перехватывает касания: у Canvas нет pointerInput.
 */
@Composable
fun SwipeTrailOverlay(
    trail: SwipeTrailState,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 5.dp
) {
    // Читаем точки внутри этого композабла: перерисовывается только слой следа,
    // а не вся клавиатура на каждое событие движения пальца.
    val points: List<Offset> = trail.points
    if (points.size < 2) return

    Canvas(modifier) {
        val path = Path()
        path.moveTo(points.first().x, points.first().y)
        for (index in 1 until points.size) {
            path.lineTo(points[index].x, points[index].y)
        }

        drawPath(
            path = path,
            color = color.copy(alpha = color.alpha * 0.35f),
            style = Stroke(
                width = strokeWidth.toPx() * 2.4f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = strokeWidth.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
