package com.aikeybot.keyboard.data

/**
 * Импорт языков из системных настроек Android при первом запуске.
 *
 * Берём только поддерживаемые приложением коды, сохраняя порядок системного
 * списка. Если ни один системный язык не поддерживается — оставляем fallback,
 * чтобы клавиатура не осталась без раскладки.
 */
object SystemLanguageImport {

    fun select(
        systemLanguageCodes: List<String>,
        supported: Set<String>,
        fallback: Set<String>
    ): Set<String> {
        val result = LinkedHashSet<String>()
        for (raw in systemLanguageCodes) {
            val code = raw.trim().lowercase().substringBefore('-').substringBefore('_')
            if (code in supported) result.add(code)
        }
        return if (result.isEmpty()) fallback else result
    }
}
