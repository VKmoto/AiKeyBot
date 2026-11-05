package com.aikeybot.keyboard.model

/** Тип источника текста в нижней ленте. */
enum class SourceType {
    CLIPBOARD,
    INPUT,
    CAPTURE
}

/** Выбранный источник: буфер обмена, поле ввода или захваченное сообщение. */
data class SourceSelection(
    val type: SourceType,
    val text: String
)
