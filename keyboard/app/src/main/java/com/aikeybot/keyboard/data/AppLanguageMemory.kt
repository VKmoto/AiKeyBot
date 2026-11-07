package com.aikeybot.keyboard.data

/**
 * Память «приложение → последний выбранный язык».
 *
 * Хранится строкой вида `org.telegram.messenger=ru\nru.mail=ru`, чтобы не тащить
 * JSON-парсер в настройки. Список ограничен: старые приложения вытесняются,
 * иначе строка растёт бесконечно.
 */
object AppLanguageMemory {

    /** Сколько приложений помним. */
    const val MAX_ENTRIES = 40

    fun decode(raw: String?): LinkedHashMap<String, String> {
        val result = LinkedHashMap<String, String>()
        if (raw.isNullOrBlank()) return result
        for (line in raw.lineSequence()) {
            val index = line.indexOf('=')
            if (index <= 0 || index == line.lastIndex) continue
            val packageName = line.substring(0, index).trim()
            val language = line.substring(index + 1).trim()
            if (packageName.isEmpty() || language.isEmpty()) continue
            if (!packageName.contains('.') || language.length !in 2..5) continue
            result[packageName] = language
        }
        return result
    }

    fun encode(entries: Map<String, String>): String =
        entries.entries.joinToString("\n") { (packageName, language) -> "$packageName=$language" }

    /** Добавляет или заменяет язык приложения, вытесняя самые старые записи. */
    fun withEntry(raw: String?, packageName: String, language: String): String {
        if (packageName.isBlank() || language.isBlank()) return raw.orEmpty()
        val entries = decode(raw)
        entries.remove(packageName)
        entries[packageName] = language
        while (entries.size > MAX_ENTRIES) {
            val oldest = entries.keys.first()
            entries.remove(oldest)
        }
        return encode(entries)
    }

    /** Язык приложения или null, если оно ещё не встречалось. */
    fun languageFor(raw: String?, packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return decode(raw)[packageName]
    }
}
