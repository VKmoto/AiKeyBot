package com.aikeybot.keyboard.swipe

/**
 * Клавиша в координатах клавиатуры (пиксели контейнера клавиш).
 * Движок свайп-набора использует центры клавиш, чтобы построить «путь» слова.
 */
data class SwipeKey(
    val code: Char,
    val centerX: Float,
    val centerY: Float
) {
    fun squaredDistanceFrom(x: Float, y: Float): Float {
        val dx = centerX - x
        val dy = centerY - y
        return dx * dx + dy * dy
    }
}