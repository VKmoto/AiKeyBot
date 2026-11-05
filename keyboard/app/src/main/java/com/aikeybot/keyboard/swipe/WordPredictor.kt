package com.aikeybot.keyboard.swipe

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
                if (result.none { it.equals(entry.text, ignoreCase = true) }) {
                    result.add(entry.text)
                    if (result.size >= limit) break
                }
            }
        }
        return result
    }
}
