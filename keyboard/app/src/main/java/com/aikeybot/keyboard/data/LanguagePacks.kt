package com.aikeybot.keyboard.data

import com.aikeybot.keyboard.swipe.WordEntry
import com.aikeybot.keyboard.swipe.WordPredictor
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Предикторы для скачанных языков.
 *
 * RU и EN вшиты в APK и живут отдельно ([WordPredictor] из assets), а немецкий,
 * французский и испанский подгружаются из [LanguagePackStore] по требованию.
 * Построение предиктора — это группировка 20k слов, поэтому результат кэшируется:
 * на каждое нажатие словарь заново не разбирается.
 */
object LanguagePacks {

    private val wordsCache = ConcurrentHashMap<String, List<WordEntry>>()
    private val predictorCache = ConcurrentHashMap<String, WordPredictor>()

    /**
     * Слова скачанного пакета (для свайпа и подсказок).
     * Пустой список — пакета нет или он битый.
     */
    fun words(root: File, language: String): List<WordEntry> {
        wordsCache[language]?.let { return it }
        val entries = load(root, language)
        if (entries.isNotEmpty()) wordsCache[language] = entries
        return entries
    }

    /** Предиктор для языка или null, если пакет не скачан. */
    fun predictor(root: File, language: String): WordPredictor? {
        predictorCache[language]?.let { return it }
        val entries = words(root, language)
        if (entries.size < LanguagePackStore.MIN_VALID_WORDS) return null
        return WordPredictor(entries).also { predictorCache[language] = it }
    }

    private fun load(root: File, language: String): List<WordEntry> {
        if (!LanguagePackStore.isInstalled(root, language)) return emptyList()
        return try {
            LanguagePackStore.parse(LanguagePackStore.file(root, language).readText())
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Забыть пакет после удаления или повторной загрузки. */
    fun forget(language: String) {
        wordsCache.remove(language)
        predictorCache.remove(language)
    }

    fun clear() {
        wordsCache.clear()
        predictorCache.clear()
    }
}
