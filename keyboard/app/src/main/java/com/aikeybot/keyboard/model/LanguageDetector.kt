package com.aikeybot.keyboard.model

/**
 * Определение языка ввода.
 *
 * Два сигнала:
 *  1. подсказка поля ([android.view.inputmethod.EditorInfo.hintLocales]) — самый
 *     надёжный, его выставляет само приложение (например, «en» для e-mail);
 *  2. письменность текста перед курсором: кириллица → русский, латиница → английский.
 *
 * Правила осторожные: язык должен быть включён в настройках, текущий язык не меняем
 * без причины, а неизвестные письменности (арабица, иероглифы) игнорируем.
 */
object LanguageDetector {

    /** Язык по подсказке локали: "ru-RU" -> RU, "de" -> DE. */
    fun byLocale(locale: String?): KeyboardLayoutType? {
        val code = locale?.trim()?.lowercase()?.take(2) ?: return null
        return KeyboardLayoutType.values().firstOrNull { it.languageId == code }
    }

    /**
     * Язык по тексту: побеждает письменность, букв которой больше.
     * Если букв нет или поровну — null (пусть остаётся текущий язык).
     */
    fun byScript(text: String?): KeyboardLayoutType? {
        if (text.isNullOrEmpty()) return null
        var cyrillic = 0
        var latin = 0
        var ukrainian = 0
        for (symbol in text) {
            when {
                symbol in 'а'..'я' || symbol == 'ё' || symbol in 'А'..'Я' || symbol == 'Ё' -> cyrillic++
                symbol in 'a'..'z' || symbol in 'A'..'Z' -> latin++
            }
            if (symbol in "іїєґІЇЄҐ") {
                cyrillic++
                ukrainian++
            }
        }
        return when {
            // Украинские і/ї/є/ґ не встречаются в русском — это надёжный признак.
            ukrainian >= 2 && ukrainian * 5 >= cyrillic -> KeyboardLayoutType.UK
            cyrillic > latin && cyrillic > 0 -> KeyboardLayoutType.RU
            latin > cyrillic && latin > 0 -> KeyboardLayoutType.EN
            else -> null
        }
    }

    /**
     * Какой язык стоит включить для поля.
     *
     * @param textBeforeCursor текст перед курсором (может быть пустым)
     * @param hintLocales подсказки поля в порядке приоритета
     * @param enabledIds включённые в настройках языки
     * @param current текущий язык
     * @return язык для переключения или null, если менять не нужно
     */
    fun detect(
        textBeforeCursor: String?,
        hintLocales: List<String>,
        enabledIds: Set<String>,
        current: KeyboardLayoutType
    ): KeyboardLayoutType? {
        // Если в поле уже есть текст — верим письменности: подсказка поля бывает
        // неточной (в мессенджерах hintLocales иногда «en» даже для русского чата).
        val byText = byScript(textBeforeCursor)
        if (byText != null) {
            val textId = byText.languageId ?: return null
            if (byText == current || textId !in enabledIds) return null
            return byText
        }

        // Пустое поле — смотрим подсказку приложения (e-mail, URL, поиск).
        for (hint in hintLocales) {
            val language = byLocale(hint) ?: continue
            val id = language.languageId ?: continue
            if (id in enabledIds && language != current) return language
        }
        return null
    }
}
