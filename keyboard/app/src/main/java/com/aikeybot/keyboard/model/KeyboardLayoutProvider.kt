package com.aikeybot.keyboard.model

/**
 * Поставщик раскладок из данных [LanguageLayouts]: буквы собираются в ряды,
 * Shift/Backspace и нижняя строка общие для всех языков.
 */
object KeyboardLayoutProvider {

    // Языковые раскладки: ряды строятся из данных, а не из кода.
    val ruLayout = lettersLayout(LanguageLayouts.russian)
    val enLayout = lettersLayout(LanguageLayouts.english)
    val deLayout = lettersLayout(LanguageLayouts.german)
    val frLayout = lettersLayout(LanguageLayouts.french)
    val esLayout = lettersLayout(LanguageLayouts.spanish)
    val itLayout = lettersLayout(LanguageLayouts.italian)
    val ptLayout = lettersLayout(LanguageLayouts.portuguese)
    val plLayout = lettersLayout(LanguageLayouts.polish)
    val trLayout = lettersLayout(LanguageLayouts.turkish)
    val ukLayout = lettersLayout(LanguageLayouts.ukrainian)

    /** Раскладка по типу: для [KeyboardLayoutType.SYMBOLS*] — страницы символов. */
    fun layoutFor(type: KeyboardLayoutType): List<List<KeyModel>> = when (type) {
        KeyboardLayoutType.RU -> ruLayout
        KeyboardLayoutType.EN -> enLayout
        KeyboardLayoutType.DE -> deLayout
        KeyboardLayoutType.FR -> frLayout
        KeyboardLayoutType.ES -> esLayout
        KeyboardLayoutType.IT -> itLayout
        KeyboardLayoutType.PT -> ptLayout
        KeyboardLayoutType.PL -> plLayout
        KeyboardLayoutType.TR -> trLayout
        KeyboardLayoutType.UK -> ukLayout
        KeyboardLayoutType.SYMBOLS -> symbolsLayout
        KeyboardLayoutType.SYMBOLS_2 -> symbols2Layout
    }

    /**
     * Собирает полную раскладку языка: три ряда букв (в третьем Shift и Backspace)
     * плюс общая нижняя строка.
     */
    private fun lettersLayout(language: LanguageLayout): List<List<KeyModel>> {
        val letterRows = language.rows.mapIndexed { index, row ->
            val keys = row.map { letter -> letterKey(letter, language) }
            if (index < language.rows.lastIndex) {
                keys
            } else {
                listOf(KeyModel(action = KeyAction.SHIFT, weight = 1.4f)) +
                    keys +
                    listOf(KeyModel(action = KeyAction.DELETE, weight = 1.4f))
            }
        }
        return letterRows + listOf(lettersBottomRow())
    }

    private fun letterKey(letter: String, language: LanguageLayout): KeyModel {
        val variants = language.longPress[letter.first().lowercaseChar()].orEmpty()
        return KeyModel(
            primaryText = letter,
            // Подсказку в углу показываем, только когда вариант один: иначе нужен
            // выбор из нескольких (его показывает лента вариантов).
            secondaryText = if (variants.size == 1) variants.first() else null,
            longPress = variants
        )
    }

    private fun lettersBottomRow() = listOf(
        KeyModel(primaryText = "?123", action = KeyAction.SWITCH_TO_SYMBOLS, weight = 1.2f),
        KeyModel(primaryText = "🌐", action = KeyAction.SWITCH_LANGUAGE, weight = 0.8f),
        KeyModel(primaryText = ",", weight = 1.0f),
        KeyModel(primaryText = " ", action = KeyAction.SPACE, weight = 3.6f),
        KeyModel(primaryText = ".", secondaryText = ",", weight = 1.0f),
        // Долгое нажатие на Enter печатает «/» — быстрый вход в команды шаблонов.
        KeyModel(primaryText = "↵", secondaryText = "/", action = KeyAction.ENTER, weight = 1.3f)
    )

    // Раскладка цифр и спецсимволов
    val symbolsLayout = listOf(
        // Ряд 1: Цифры
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { KeyModel(primaryText = it) },
        // Ряд 2: Символы
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/").map { KeyModel(primaryText = it) },
        // Ряд 3
        listOf(
            KeyModel(primaryText = "=/<", action = KeyAction.SWITCH_TO_MORE_SYMBOLS, weight = 1.2f)
        ) + listOf("*", "\"", "'", ":", ";", "!", "?").map { KeyModel(primaryText = it) } + listOf(
            KeyModel(action = KeyAction.DELETE, weight = 1.4f)
        ),
        // Ряд 4: АБВ/ABC, Запятая, Пробел, Точка, Ввод
        listOf(
            KeyModel(primaryText = "ABC", action = KeyAction.SWITCH_TO_LETTERS, weight = 1.4f),
            KeyModel(primaryText = ",", weight = 1.0f),
            KeyModel(primaryText = " ", action = KeyAction.SPACE, weight = 4.2f),
            KeyModel(primaryText = ".", secondaryText = ",", weight = 1.0f),
            KeyModel(primaryText = "↵", secondaryText = "/", action = KeyAction.ENTER, weight = 1.4f)
        )
    )

    // Страница редких символов (переход по клавише «=/<»)
    val symbols2Layout = listOf(
        // Ряд 1
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ").map { KeyModel(primaryText = it) },
        // Ряд 2
        listOf("£", "€", "$", "¢", "^", "°", "=", "{", "}", "\\").map { KeyModel(primaryText = it) },
        // Ряд 3
        listOf(
            KeyModel(primaryText = "?123", action = KeyAction.SWITCH_TO_SYMBOLS, weight = 1.2f)
        ) + listOf("%", "©", "®", "™", "✓", "[", "]").map { KeyModel(primaryText = it) } + listOf(
            KeyModel(action = KeyAction.DELETE, weight = 1.4f)
        ),
        // Ряд 4
        listOf(
            KeyModel(primaryText = "АБВ", action = KeyAction.SWITCH_TO_LETTERS, weight = 1.4f),
            KeyModel(primaryText = ",", weight = 1.0f),
            KeyModel(primaryText = " ", action = KeyAction.SPACE, weight = 4.2f),
            KeyModel(primaryText = ".", secondaryText = ",", weight = 1.0f),
            KeyModel(primaryText = "↵", secondaryText = "/", action = KeyAction.ENTER, weight = 1.4f)
        )
    )
}
