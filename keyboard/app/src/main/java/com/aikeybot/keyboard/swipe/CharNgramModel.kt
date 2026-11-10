package com.aikeybot.keyboard.swipe

import android.content.res.AssetManager
import kotlin.math.log

/**
 * Компактная модель символьных 3–5-грамм.
 *
 * Нужна не для генерации слов, а для ранжирования уже существующих кандидатов:
 * насколько последовательность букв похожа на русскую речь. Считается по
 * словарю (FrequencyWords/OpenSubtitles, CC BY-SA 4.0) и словоформам OpenCorpora.
 */
class CharNgramModel private constructor(
    private val tables: Map<Int, Map<String, Double>>,
) {

    companion object {
        private val N_GRAM_RANGE = 3..5

        fun load(assets: AssetManager): CharNgramModel? {
            val tables = HashMap<Int, Map<String, Double>>()
            for (n in N_GRAM_RANGE) {
                val counts = HashMap<String, Int>()
                var total = 0L
                try {
                    assets.open("swipe/char_${n}grams.txt").bufferedReader().useLines { lines ->
                        for (line in lines) {
                            if (line.isBlank() || line.startsWith("#")) continue
                            val parts = line.split(' ')
                            if (parts.size != 2) continue
                            val value = parts[1].toIntOrNull() ?: continue
                            counts[parts[0]] = value
                            total += value
                        }
                    }
                } catch (_: Exception) {
                    continue
                }
                if (counts.isEmpty() || total <= 0) continue
                val vocab = counts.size.toDouble()
                tables[n] = counts.mapValues { (_, value) ->
                    log((value.toDouble() + 1.0) / (total.toDouble() + vocab))
                }
            }
            return if (tables.isEmpty()) null else CharNgramModel(tables)
        }
    }

    /** Средний логарифм вероятности; чем выше, тем «естественнее» слово. */
    fun score(word: String): Double {
        val lower = word.lowercase()
        var sum = 0.0
        var count = 0
        for (n in N_GRAM_RANGE) {
            val table = tables[n] ?: continue
            if (lower.length < n) continue
            for (i in 0..(lower.length - n)) {
                sum += table[lower.substring(i, i + n)] ?: -12.0
                count++
            }
        }
        return if (count == 0) Double.NEGATIVE_INFINITY else sum / count
    }
}
