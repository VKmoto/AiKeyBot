package com.aikeybot.keyboard.data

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

    private val cache = ConcurrentHashMap<String, WordPredictor>()

    /** Предиктор для языка или null, если пакет не скачан. */
    fun predictor(root: File, language: String): WordPredictor? {
        cache[language]?.let { return it }
        if (!LanguagePackStore.isInstalled(root, language)) return null

        val entries = try {
            LanguagePackStore.parse(LanguagePackStore.file(root, language).readText())
        } catch (e: Exception) {
            return null
        }
        if (entries.size < LanguagePackStore.MIN_VALID_WORDS) return null

        return WordPredictor(entries).also { cache[language] = it }
    }

    /** Забыть пакет после удаления или повторной загрузки. */
    fun forget(language: String) {
        cache.remove(language)
    }

    fun clear() {
        cache.clear()
    }
}
