package com.aikeybot.keyboard.model

/**
 * Поставщик статических раскладок ЙЦУКЕН, QWERTY и спецсимволов
 */
object KeyboardLayoutProvider {

    // Русская раскладка (ЙЦУКЕН)
    val ruLayout = listOf(
        // Ряд 1
        listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х", "ъ").map { KeyModel(primaryText = it) },
        // Ряд 2
        listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э").map { KeyModel(primaryText = it) },
        // Ряд 3: Shift + буквы + Backspace
        listOf(
            KeyModel(action = KeyAction.SHIFT, weight = 1.4f)
        ) + listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю").map { KeyModel(primaryText = it) } + listOf(
            KeyModel(action = KeyAction.DELETE, weight = 1.4f)
        ),
        // Ряд 4: ?123, Язык, Запятая, Пробел, Запятая, Ввод
        listOf(
            KeyModel(primaryText = "?123", action = KeyAction.SWITCH_TO_SYMBOLS, weight = 1.2f),
            KeyModel(primaryText = "🌐", action = KeyAction.SWITCH_LANGUAGE, weight = 0.8f),
            KeyModel(primaryText = "⚙", action = KeyAction.SETTINGS, weight = 0.8f),
            KeyModel(primaryText = ",", weight = 1.0f),
            KeyModel(primaryText = " ", action = KeyAction.SPACE, weight = 3.2f),
            KeyModel(primaryText = ".", secondaryText = ",", weight = 1.0f),
            KeyModel(primaryText = "↵", action = KeyAction.ENTER, weight = 1.3f)
        )
    )

    // Английская раскладка (QWERTY)
    val enLayout = listOf(
        // Ряд 1
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p").map { KeyModel(primaryText = it) },
        // Ряд 2
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").map { KeyModel(primaryText = it) },
        // Ряд 3: Shift + буквы + Backspace
        listOf(
            KeyModel(action = KeyAction.SHIFT, weight = 1.4f)
        ) + listOf("z", "x", "c", "v", "b", "n", "m").map { KeyModel(primaryText = it) } + listOf(
            KeyModel(action = KeyAction.DELETE, weight = 1.4f)
        ),
        // Ряд 4: ?123, Язык, Запятая, Пробел, Запятая, Ввод
        listOf(
            KeyModel(primaryText = "?123", action = KeyAction.SWITCH_TO_SYMBOLS, weight = 1.2f),
            KeyModel(primaryText = "🌐", action = KeyAction.SWITCH_LANGUAGE, weight = 0.8f),
            KeyModel(primaryText = "⚙", action = KeyAction.SETTINGS, weight = 0.8f),
            KeyModel(primaryText = ",", weight = 1.0f),
            KeyModel(primaryText = " ", action = KeyAction.SPACE, weight = 3.2f),
            KeyModel(primaryText = ".", secondaryText = ",", weight = 1.0f),
            KeyModel(primaryText = "↵", action = KeyAction.ENTER, weight = 1.3f)
        )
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
            KeyModel(primaryText = "⚙", action = KeyAction.SETTINGS, weight = 0.9f),
            KeyModel(primaryText = ",", weight = 1.0f),
            KeyModel(primaryText = " ", action = KeyAction.SPACE, weight = 3.6f),
            KeyModel(primaryText = ".", secondaryText = ",", weight = 1.0f),
            KeyModel(primaryText = "↵", action = KeyAction.ENTER, weight = 1.4f)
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
            KeyModel(primaryText = "⚙", action = KeyAction.SETTINGS, weight = 0.9f),
            KeyModel(primaryText = ",", weight = 1.0f),
            KeyModel(primaryText = " ", action = KeyAction.SPACE, weight = 3.6f),
            KeyModel(primaryText = ".", secondaryText = ",", weight = 1.0f),
            KeyModel(primaryText = "↵", action = KeyAction.ENTER, weight = 1.4f)
        )
    )
}
