package com.aikeybot.keyboard.model

/**
 * Правила текстового ввода, вынесенные из AiKeyBoardService:
 * прижимание пунктуации, автозаглавная и редкие варианты символов.
 */
object KeyboardTextRules {

    /** Закрывающая пунктуация, которую прижимаем к предыдущему слову. */
    val attachedPunctuation = setOf('.', ',', '!', '?', ';', ':', ')', ']', '}', '»', '"', '\'')

    /** Редкие варианты символов для долгого нажатия. */
    val symbolVariants = mapOf(
        "$" to listOf("₹", "¥", "₽", "€", "¢", "£"),
        "€" to listOf("£", "¥", "₽", "$", "¢"),
        "₽" to listOf("$", "€", "¥", "£"),
        "£" to listOf("€", "$", "¥", "₽"),
        "%" to listOf("‰", "℅"),
        "©" to listOf("®", "™"),
        "®" to listOf("©", "™"),
        "™" to listOf("©", "®"),
        "=" to listOf("≈", "≠", "≤", "≥"),
        "+" to listOf("±", "−", "×", "÷"),
        "-" to listOf("—", "–", "−"),
        "/" to listOf("\\", "|"),
        "\"" to listOf("'", "«", "»", "„", "“"),
        "'" to listOf("\"", "«", "»", "‘", "’"),
        "!" to listOf("¡", "?"),
        "?" to listOf("¿", "!"),
        ":" to listOf(";", "…"),
        ";" to listOf(":", "…")
    )

    /** Автозаглавная: пустое поле или после . ! ? */
    fun isAutoCapContext(beforeCursor: String): Boolean {
        val trimmed = beforeCursor.trimEnd()
        if (trimmed.isEmpty()) return true
        return trimmed.last() in ".!?"
    }
}
