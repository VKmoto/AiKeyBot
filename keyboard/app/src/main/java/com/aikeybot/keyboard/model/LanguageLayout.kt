package com.aikeybot.keyboard.model

/**
 * Данные одной языковой раскладки: только буквы и их долгие нажатия.
 *
 * Раскладка описывается данными, а не кодом: чтобы добавить язык, достаточно
 * добавить [LanguageLayout] в [LanguageLayouts] — клавиатура соберёт ряды сама
 * (Shift, Backspace и нижняя строка общие для всех языков).
 */
data class LanguageLayout(
    /** BCP-47-подобный идентификатор: "ru", "en", "de". */
    val id: String,
    /** Название для настроек. */
    val title: String,
    /** Ряды букв (без Shift, Backspace и нижней строки). */
    val rows: List<List<String>>,
    /** Долгое нажатие: буква -> варианты (акценты, лигатуры). */
    val longPress: Map<Char, List<String>> = emptyMap(),
)
