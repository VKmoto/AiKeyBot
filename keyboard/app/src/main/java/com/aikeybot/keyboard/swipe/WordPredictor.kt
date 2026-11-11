package com.aikeybot.keyboard.swipe

import kotlin.math.abs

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
 * Подсказки слов по префиксу (как в Gboard) и мягкий поиск опечаток.
 *
 * Словарь один раз группируется по первой букве и сортируется по частоте,
 * поэтому на каждое нажатие фильтруется только небольшой бакет, а не все ~70k слов.
 */
class WordPredictor(
    entries: List<WordEntry>,
    private val charModel: CharNgramModel? = null,
    private val bigramModel: BigramModel? = null,
    lemmaWords: Set<String> = emptySet(),
) {

    private companion object {
        /** Для двойного исправления (расстояние 2) нужен частый кандидат. */
        const val DISTANCE_TWO_MIN_FREQUENCY = 10
    }

    private val lemmas: Set<String> = lemmaWords.map { it.lowercase() }.toSet()

    private val byFirstChar: Map<Char, List<WordEntry>> = entries
        .asSequence()
        .filter { it.text.length >= 2 && it.text.all { ch -> ch.isLetter() } }
        .groupBy { it.text.first().lowercaseChar() }
        .mapValues { (_, words) ->
            words.sortedWith(
                compareByDescending<WordEntry> { isLemma(it.text) }
                    .thenByDescending { it.frequency }
            )
        }

    /** Все известные слова в нижнем регистре, отсортированы для бинарного поиска. */
    private val knownWords: Array<String> = entries
        .asSequence()
        .filter { it.text.all { ch -> ch.isLetter() } }
        .map { it.text.lowercase() }
        .distinct()
        .sorted()
        .toList()
        .toTypedArray()

    /** Основная форма (лемма) — она должна идти раньше словоформ. */
    fun isLemma(word: String): Boolean = lemmas.contains(word.lowercase())

    /** Стабильно поднимает леммы выше вариаций, сохраняя исходный порядок. */
    fun orderSuggestions(words: List<String>): List<String> = words
        .withIndex()
        .sortedWith(compareByDescending<IndexedValue<String>> { isLemma(it.value) }
            .thenBy { it.index })
        .map { it.value }

    /** Есть ли такое слово в словаре (регистр не важен). */
    fun isKnown(word: String): Boolean {
        if (word.isEmpty()) return false
        return knownWords.binarySearch(word.lowercase()) >= 0
    }

    /**
     * Ищет исправление для слова с опечаткой.
     *
     * Мягкий режим: клавиатура ничего не заменяет сама, а только предлагает
     * кандидата в ленте подсказок — замена происходит по нажатию.
     *
     * * известные слова не трогаем;
     * * слова короче 3 букв не трогаем (слишком много ложных срабатываний);
     * * расстояние — 1; для слов от 5 букв допускаем 2, но только для частых
     *   и естественных по n-граммам кандидатов;
     * * редкие слова-кандидаты отбрасываем, но порог низкий: во встроенном словаре
     *   частоты сжаты в шкалу 1..1000, и почти все слова имеют частоту меньше 40;
     * * при расстоянии 2 требуем частоту выше — двойное исправление рискованное;
     * * регистр набранного слова сохраняем.
     */
    fun correctionFor(word: String, minFrequency: Int = 2): String? {
        if (word.length < 3 || word.any { !it.isLetter() }) return null
        if (isKnown(word)) return null

        val lower = word.lowercase()
        // С 5 букв допускаем расстояние 2, но только для частых и «естественных»
        // кандидатов — иначе появляется слишком много ложных исправлений.
        val maxDistance = if (lower.length >= 5) 2 else 1
        val bucket = byFirstChar[lower.first()] ?: return null

        var best: WordEntry? = null
        var bestDistance = maxDistance + 1
        var bestNatural = Double.NEGATIVE_INFINITY
        for (entry in bucket) {
            if (abs(entry.text.length - lower.length) > maxDistance) continue
            val distance = editDistanceAtMost(lower, entry.text.lowercase(), maxDistance)
            if (distance > maxDistance) continue
            // Обычные слова ниже порога не берём, но редкую лемму при одной
            // правке можно: «проки» → «прок» (лемма есть, частота 1).
            val lowFrequencyLemma = distance == 1 && entry.frequency >= 1 && isLemma(entry.text)
            if (entry.frequency < minFrequency && !lowFrequencyLemma) continue
            // Два исправления подряд — принимаем только уверенного кандидата.
            if (distance == 2 && entry.frequency < DISTANCE_TWO_MIN_FREQUENCY) continue
            val natural = charModel?.score(entry.text) ?: 0.0
            if (distance == 2 && charModel != null && natural < -5.0) continue
            val entryIsLemma = isLemma(entry.text)
            val bestIsLemma = best?.let { isLemma(it.text) } ?: false
            if (distance < bestDistance ||
                (distance == bestDistance && entryIsLemma && !bestIsLemma) ||
                (distance == bestDistance && entryIsLemma == bestIsLemma && natural > bestNatural) ||
                (distance == bestDistance && entryIsLemma == bestIsLemma && natural == bestNatural &&
                    entry.frequency > (best?.frequency ?: -1))
            ) {
                best = entry
                bestDistance = distance
                bestNatural = natural
            }
        }

        val candidate = best ?: return null
        return if (word.first().isUpperCase()) capitalizeFirst(candidate.text) else candidate.text
    }

    /** Следующие слова по биграммам; пусто, если модели/контекста нет. */
    fun nextWords(previous: String, limit: Int = 3): List<String> =
        bigramModel?.nextWords(previous, limit).orEmpty()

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

/**
 * Расстояние редактирования (Левенштейн + перестановки соседних букв).
 *
 * Возвращает `limit + 1`, если слова заведомо дальше: перебор кандидатов тогда
 * не считает полную матрицу для каждого слова и не тормозит ввод.
 */
private fun editDistanceAtMost(a: String, b: String, limit: Int): Int {
    if (a == b) return 0
    if (abs(a.length - b.length) > limit) return limit + 1

    var previous: IntArray? = null
    var current = IntArray(b.length + 1) { it }

    for (i in 1..a.length) {
        val row = IntArray(b.length + 1)
        row[0] = i
        var rowMinimum = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var value = minOf(row[j - 1] + 1, current[j] + 1, current[j - 1] + cost)
            // Перестановка соседних букв: «привте» <-> «привет».
            if (i > 1 && j > 1 &&
                a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]
            ) {
                val transposition = (previous?.get(j - 2) ?: Int.MAX_VALUE) + 1
                if (transposition < value) value = transposition
            }
            row[j] = value
            if (value < rowMinimum) rowMinimum = value
        }
        if (rowMinimum > limit) return limit + 1
        previous = current
        current = row
    }
    val distance = current[b.length]
    return if (distance > limit) limit + 1 else distance
}
