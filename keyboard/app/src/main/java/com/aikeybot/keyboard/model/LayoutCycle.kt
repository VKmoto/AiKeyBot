package com.aikeybot.keyboard.model

/**
 * Переключение языков глобусом: листаются только включённые в настройках языки.
 *
 * Логика вынесена из сервиса, чтобы её можно было проверить без Android.
 */
object LayoutCycle {

    /**
     * Включённые языковые раскладки в фиксированном порядке [KeyboardLayoutType].
     * Если набор пуст — русский и английский.
     */
    fun languages(enabledIds: Set<String>): List<KeyboardLayoutType> {
        val enabled = ArrayList<KeyboardLayoutType>()
        for (type in KeyboardLayoutType.values()) {
            val id = type.languageId ?: continue
            if (id in enabledIds) enabled.add(type)
        }
        return enabled.ifEmpty { listOf(KeyboardLayoutType.RU, KeyboardLayoutType.EN) }
    }

    /**
     * Язык при старте: сохранённый в прошлый раз, если он всё ещё включён,
     * иначе первый включённый.
     */
    fun restore(savedId: String?, enabledIds: Set<String>): KeyboardLayoutType {
        val languages = languages(enabledIds)
        return languages.firstOrNull { it.languageId == savedId } ?: languages.first()
    }

    /**
     * Язык при возврате с цифр/символов: тот, с которого ушли, если он всё ещё
     * включён; иначе первый включённый.
     */
    fun afterSymbols(saved: KeyboardLayoutType?, enabledIds: Set<String>): KeyboardLayoutType {
        val languages = languages(enabledIds)
        return saved?.takeIf { it in languages } ?: languages.first()
    }

    /** Следующий язык после [current]; страницы символов возвращают к первому языку. */
    fun next(current: KeyboardLayoutType, enabledIds: Set<String>): KeyboardLayoutType {
        val list = languages(enabledIds)
        val index = list.indexOf(current)
        return if (index == -1) list.first() else list[(index + 1) % list.size]
    }
}
