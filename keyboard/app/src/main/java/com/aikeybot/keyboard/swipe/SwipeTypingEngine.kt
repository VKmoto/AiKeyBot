package com.aikeybot.keyboard.swipe

/** Слово словаря. Более высокая частота повышает шанс быть выбранным. */
data class WordEntry(val text: String, val frequency: Int = 0)

/**
 * Абстракция движка свайп-набора.
 *
 * Позволяет менять реализацию без правок в UI/сервисе: сейчас это
 * [AnySoftKeyboardSwipeEngine] (порт алгоритма AnySoftKeyboard, Apache-2.0),
 * при необходимости — CleverKeys или собственный декодер.
 */
interface SwipeTypingEngine {
    /** Задать словарь слов. */
    fun setDictionary(words: List<WordEntry>)

    /** Добавить точку траектории. Возвращает true, если точка принята. */
    fun addPoint(x: Float, y: Float): Boolean

    /** Сбросить текущую траекторию. */
    fun clearGesture()

    /** До [max] лучших вариантов для текущей траектории. */
    fun candidates(max: Int = 3): List<String>

    /** Готов ли движок (словарь загружен). */
    fun isReady(): Boolean
}