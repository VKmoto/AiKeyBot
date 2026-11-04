package com.aikeybot.keyboard.swipe

/**
 * Точка замены движка свайп-набора.
 * Чтобы подключить CleverKeys/собственный декодер — добавьте значение в [SwipeEngineType]
 * и ветку в [create]; остальной код менять не потребуется.
 */
enum class SwipeEngineType {
    NONE,
    ANYSOFT_KEYBOARD
}

object SwipeTypingProvider {

    fun create(type: SwipeEngineType, keys: List<SwipeKey>): SwipeTypingEngine? =
        when (type) {
            SwipeEngineType.ANYSOFT_KEYBOARD -> AnySoftKeyboardSwipeEngine(keys)
            SwipeEngineType.NONE -> null
        }
}