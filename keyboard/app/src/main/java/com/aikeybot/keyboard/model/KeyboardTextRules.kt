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

    //: URL/email-токен: схема или www в начале.
    private val urlToken = Regex("""(?i)^(?:https?://|www\.)\S*$""")
    //: Похоже на email: что-то@что-то.
    private val emailToken = Regex("""(?i)^\S+@\S+$""")
    //: Домен, возможно недописанный («mail.», «aikeybot.ru/legal»).
    private val domainToken = Regex("""(?i)^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.[a-z0-9.-]*(?:/\S*)?$""")

    /** Текущее «слово» перед курсором (после последнего пробела/перевода строки). */
    private fun currentToken(beforeCursor: String): String {
        var end = beforeCursor.length
        while (end > 0 && beforeCursor[end - 1].isWhitespace()) end--
        var start = end
        while (start > 0 && !beforeCursor[start - 1].isWhitespace()) start--
        return beforeCursor.substring(start, end)
    }

    /** Похоже на URL/email: после точки не включаем автозаглавную до пробела. */
    fun looksLikeUrlOrEmail(token: String): Boolean =
        urlToken.matches(token) || emailToken.matches(token) || domainToken.matches(token)

    /** Автозаглавная: пустое поле или после . ! ?, но не внутри URL/email. */
    fun isAutoCapContext(beforeCursor: String): Boolean {
        val trimmed = beforeCursor.trimEnd()
        if (trimmed.isEmpty()) return true
        if (looksLikeUrlOrEmail(currentToken(trimmed))) return false
        return trimmed.last() in ".!?"
    }
}
