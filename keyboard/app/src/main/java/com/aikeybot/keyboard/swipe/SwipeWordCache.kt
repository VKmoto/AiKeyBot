package com.aikeybot.keyboard.swipe

/**
 * Процесс-кэш словаря и индекса подсказок.
 * Пересоздание IME-сервиса не должно заново парсить ~70k слов и сортировать их.
 */
object SwipeWordCache {
    @Volatile
    var words: List<WordEntry>? = null

    @Volatile
    var predictor: WordPredictor? = null

    @Volatile
    var charModel: CharNgramModel? = null

    @Volatile
    var bigramModel: BigramModel? = null

    @Volatile
    var lemmas: Set<String>? = null
}
