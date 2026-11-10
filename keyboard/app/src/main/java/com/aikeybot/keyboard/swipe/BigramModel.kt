package com.aikeybot.keyboard.swipe

import android.content.res.AssetManager

/**
 * Словесные биграммы для подсказки следующего слова.
 *
 * Источник: Leipzig Corpora Collection, rus_news_2020_10K (см. THIRD_PARTY_NOTICES).
 * Модель только подсказывает слова, которые уже есть в корпусе; ничего не сочиняет.
 */
class BigramModel private constructor(
    private val byPrevious: Map<String, List<Pair<String, Int>>>,
) {

    companion object {
        private const val MAX_NEXT_PER_WORD = 8

        fun load(assets: AssetManager): BigramModel? {
            val map = HashMap<String, MutableList<Pair<String, Int>>>()
            try {
                assets.open("swipe/bigrams.txt").bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank() || line.startsWith("#")) continue
                        val parts = line.split(' ')
                        if (parts.size != 3) continue
                        val count = parts[2].toIntOrNull() ?: continue
                        map.getOrPut(parts[0].lowercase()) { ArrayList() }.add(
                            parts[1].lowercase() to count
                        )
                    }
                }
            } catch (_: Exception) {
                return null
            }
            if (map.isEmpty()) return null
            val normalized = map.mapValues { (_, list) ->
                list.sortedByDescending { it.second }.take(MAX_NEXT_PER_WORD)
            }
            return BigramModel(normalized)
        }
    }

    fun nextWords(previous: String, limit: Int = 3): List<String> {
        val list = byPrevious[previous.lowercase()] ?: return emptyList()
        return list.take(limit).map { it.first }
    }
}
