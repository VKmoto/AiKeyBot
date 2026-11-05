package com.aikeybot.keyboard.data

/** Пользовательский стиль: название в списке стилей + промпт для LLM. */
data class CustomStyle(
    val title: String,
    val prompt: String
) {
    /** Пустой стиль: нет ни названия, ни промпта — показывать его в шторке нечем. */
    val isBlank: Boolean get() = title.isBlank() && prompt.isBlank()
}

/**
 * Чистые правила работы со списком пользовательских стилей.
 *
 * Здесь нет ни Android, ни SharedPreferences — поэтому правила покрыты unit-тестами.
 * Запись в настройки выполняется ровно один раз, когда пользователь завершил
 * редактирование («Сохранить», «Назад», «Готово» на клавиатуре). Пока идёт набор
 * текста, ничего не сохраняется и никуда не отправляется.
 */
object CustomStyles {

    /** Максимум стилей: список в шторке должен оставаться читаемым. */
    const val MAX_COUNT = 10
    const val MAX_TITLE_LENGTH = 40
    const val MAX_PROMPT_LENGTH = 500

    /** Обрезает пробелы и лишние символы. Применяется при сохранении, не при наборе. */
    fun normalizeTitle(value: String): String = value.trim().take(MAX_TITLE_LENGTH)

    fun normalizePrompt(value: String): String = value.trim().take(MAX_PROMPT_LENGTH)

    /**
     * Приводит сохранённый список в порядок: обрезает пробелы, выбрасывает пустые
     * и повторяющиеся стили, ограничивает количество. Вызывается при чтении настроек.
     */
    fun sanitize(styles: List<CustomStyle>): List<CustomStyle> = styles
        .map { CustomStyle(normalizeTitle(it.title), normalizePrompt(it.prompt)) }
        .filter { !it.isBlank }
        .distinct()
        .take(MAX_COUNT)

    /**
     * Возвращает список с добавленным или изменённым стилем.
     *
     * [index] — позиция редактируемого стиля; вне диапазона значит «добавить в конец».
     * Стиль без названия не сохраняется: в шторке стили выбираются именно по названию,
     * и такой стиль был бы невидимым. Если пользователь стёр оба поля, существующий
     * стиль удаляется — значит, он больше не нужен.
     */
    fun upsert(styles: List<CustomStyle>, index: Int, title: String, prompt: String): List<CustomStyle> {
        val list = styles.toMutableList()
        val normalizedTitle = normalizeTitle(title)
        val normalizedPrompt = normalizePrompt(prompt)

        if (normalizedTitle.isBlank()) {
            if (index in list.indices && normalizedPrompt.isBlank()) list.removeAt(index)
            return sanitize(list)
        }

        val updated = CustomStyle(normalizedTitle, normalizedPrompt)
        when {
            index in list.indices -> list[index] = updated
            list.size < MAX_COUNT -> list.add(updated)
        }
        // Повторы схлопываем сразу: иначе два одинаковых стиля вели бы себя как один.
        return sanitize(list)
    }

    /** Удаляет стиль по позиции; неверный индекс просто игнорируется. */
    fun remove(styles: List<CustomStyle>, index: Int): List<CustomStyle> {
        if (index !in styles.indices) return styles
        return styles.filterIndexed { position, _ -> position != index }
    }
}
