package com.aikeybot.keyboard.swipe

/**
 * Разбор текстового словаря для свайп-набора.
 * Формат строки: "слово [частота]" (частота необязательна, больше = приоритетнее).
 */
object SwipeDictionary {

    fun parse(lines: Sequence<String>): List<WordEntry> {
        val result = ArrayList<WordEntry>()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            val parts = line.split(Regex("\\s+"), limit = 2)
            val word = parts[0]
            if (word.isEmpty()) continue

            val frequency = parts.getOrNull(1)?.toIntOrNull() ?: 0
            result.add(WordEntry(word, frequency))
        }
        return result
    }
}