package com.aikeybot.keyboard.swipe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.hypot

/**
 * Траектория пальца для «трека» свайпа (как в Gboard).
 *
 * Точки копим только пока палец на экране: как только жест завершён, трек
 * стирается — слово вставляется в том же кадре, и след не остаётся висеть.
 *
 * Список ограничен [maxPoints], а слишком близкие точки отбрасываются: событий
 * движения много, и без этого каждый кадр рисовал бы сотни микро-отрезков.
 */
class SwipeTrailState(
    private val minStepPx: Float = 2f,
    private val maxPoints: Int = 120
) {

    var points by mutableStateOf<List<Offset>>(emptyList())
        private set

    val isActive: Boolean get() = points.isNotEmpty()

    fun start(point: Offset) {
        points = listOf(point)
    }

    fun add(point: Offset) {
        if (points.size >= maxPoints) return
        val last = points.lastOrNull()
        if (last != null && hypot(point.x - last.x, point.y - last.y) < minStepPx) return
        points = points + point
    }

    fun clear() {
        if (points.isNotEmpty()) points = emptyList()
    }
}
