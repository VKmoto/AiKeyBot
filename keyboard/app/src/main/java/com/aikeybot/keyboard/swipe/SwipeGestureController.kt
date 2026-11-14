package com.aikeybot.keyboard.swipe

import kotlin.math.hypot

/**
 * Связующее звено между жестом в UI и [SwipeTypingEngine].
 * Не содержит Android-зависимостей — легко тестируется.
 *
 * Защита от «случайного свайпа» при тапе:
 *  - свайп декодируется, только если набралось не меньше [minPoints] точек;
 *  - суммарный путь должен быть не меньше [minTotalDistancePx];
 *  - [canStart] может запретить свайп (например, в середине слова).
 */
class SwipeGestureController(
    private val engine: SwipeTypingEngine,
    private val canStart: () -> Boolean = { true },
    private val minPoints: Int = 3,
    private val minTotalDistancePx: Float = 0f
) {

    private var active = false
    private var points = 0
    private var totalDistance = 0f
    private var lastX = 0f
    private var lastY = 0f

    fun onDown(x: Float, y: Float) {
        engine.clearGesture()
        active = canStart()
        points = 0
        totalDistance = 0f
        lastX = x
        lastY = y
        if (active && engine.addPoint(x, y)) {
            points++
        }
    }

    fun onMove(x: Float, y: Float) {
        if (!active) return
        totalDistance += hypot(x - lastX, y - lastY)
        lastX = x
        lastY = y
        if (engine.addPoint(x, y)) {
            points++
        }
    }

    /** Отменяет распознавание, не вставляя слово. */
    fun cancel() {
        engine.clearGesture()
        active = false
        points = 0
        totalDistance = 0f
    }

    fun onUp(): List<String> {
        val isSwipe = active && points >= minPoints && totalDistance >= minTotalDistancePx
        val result = if (isSwipe) engine.candidates(3) else emptyList()
        engine.clearGesture()
        active = false
        return result
    }
}
