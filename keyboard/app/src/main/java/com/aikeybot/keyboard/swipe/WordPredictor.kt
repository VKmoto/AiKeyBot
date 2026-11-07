package com.aikeybot.keyboard.swipe

/**
 * Приводит слово-подсказку к регистру набранного префикса.
 *
 * * `«п»` + `«привет»` → `«привет»`
 * * `«П»` + `«привет»` → `«Привет»`
 * * `«ПР»` + `«привет»` → `«ПРИВЕТ»` (Caps Lock у пользователя)
 *
 * Слово с собственной заглавной буквой («Москва») не портится: замена первой
 * буквы на заглавную для него ничего не меняет.
 */
internal fun matchCase(word: String, prefix: String): String {
    val letters = prefix.filter { it.isLetter() }
    if (letters.isEmpty()) return word
    if (letters.length >= 2 && letters.all { it.isUpperCase() }) return word.uppercase()
    if (letters.first().isUpperCase()) return capitalizeFirst(word)
    return word
}

/** Заглавная первая буква, остальное не трогаем. */
internal fun capitalizeFirst(word: String): String =
    word.replaceFirstChar { it.uppercaseChar() }

/**
 * Подсказки слов по префиксу (как в Gboard).
 *
 * Словарь один раз группируется по первой букве и сортируется по частоте,
 * поэтому на каждое нажатие фильтруется только небольшой бакет, а не все ~70k слов.
 */
class WordPredictor(entries: List<WordEntry>) {

    private val byFirstChar: Map<Char, List<WordEntry>> = entries
        .asSequence()
        .filter { it.text.length >= 2 && it.text.all { ch -> ch.isLetter() } }
        .groupBy { it.text.first().lowercaseChar() }
        .mapValues { (_, words) -> words.sortedByDescending { it.frequency } }

    fun suggest(prefix: String, limit: Int = 4): List<String> {
        val normalized = prefix.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()

        val bucket = byFirstChar[normalized.first()] ?: return emptyList()
        val result = ArrayList<String>(limit)
        for (entry in bucket) {
            // ignoreCase без создания lowercase-копии на каждое слово и нажатие.
            if (entry.text.startsWith(normalized, ignoreCase = true)) {
                // Регистр набранного префикса переносим на подсказку: иначе в начале
                // предложения после автозаглавной вместо «Привет» выпадает «привет».
                val cased = matchCase(entry.text, prefix)
                if (result.none { it.equals(cased, ignoreCase = true) }) {
                    result.add(cased)
                    if (result.size >= limit) break
                }
            }
        }
        return result
    }
}
