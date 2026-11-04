package com.aikeybot.keyboard.swipe

/**
 * Связующее звено между жестом в UI и [SwipeTypingEngine].
 * Не содержит Android-зависимостей — легко тестируется.
 */
class SwipeGestureController(private val engine: SwipeTypingEngine) {

    fun onDown(x: Float, y: Float) {
        engine.clearGesture()
        engine.addPoint(x, y)
    }

    fun onMove(x: Float, y: Float) {
        engine.addPoint(x, y)
    }

    fun onUp(): List<String> {
        val result = engine.candidates(3)
        engine.clearGesture()
        return result
    }
}