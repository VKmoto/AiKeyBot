package com.aikeybot.keyboard.model

/**
 * Локализованные варианты типографики: кавычки, тире, знаки вопроса.
 *
 * Используются на долгом нажатии соответствующих клавиш страницы символов:
 * во французском это « », в немецком „ “, в испанском к кавычкам добавляются ¿ и ¡.
 */
object LanguageTypography {

    /** Кавычки языка. */
    fun quotes(languageId: String?): List<String> = when (languageId) {
        "de" -> listOf("„", "“", "‚", "‘")
        "fr" -> listOf("«", "»", "‹", "›")
        "es" -> listOf("«", "»", "“", "”")
        "ru" -> listOf("«", "»", "„", "“")
        else -> listOf("\"", "“", "”", "«")
    }

    /** Апострофы: типографская «’» удобнее прямого «'» почти всегда. */
    fun apostrophes(languageId: String?): List<String> = when (languageId) {
        "fr" -> listOf("’", "‘")
        "de" -> listOf("’", "‘")
        else -> listOf("’", "‘", "'")
    }

    /**
     * Варианты для долгого нажатия на клавишу [symbol] с учётом языка.
     * Пустой список — для этого символа локализованных вариантов нет.
     */
    fun variantsFor(symbol: String, languageId: String?): List<String> = when (symbol) {
        "\"" -> quotes(languageId)
        "'" -> apostrophes(languageId)
        "-" -> listOf("–", "—", "−")
        "?" -> if (languageId == "es") listOf("¿") else emptyList()
        "!" -> if (languageId == "es") listOf("¡") else emptyList()
        else -> emptyList()
    }

    /** Заглавная версия символа для Shift: «ß» — исключение, у неё нет простой пары. */
    fun uppercase(value: String): String = when (value) {
        "ß" -> "ẞ"
        else -> value.uppercase()
    }

    /**
     * Заглавная с учётом языка: в турецком i -> İ, а ı -> I (обычный uppercase
     * даёт I и I, что неверно).
     */
    fun uppercaseFor(value: String, languageId: String?): String =
        if (languageId == "tr") {
            value.replace('i', 'İ').replace('ı', 'I').uppercase()
        } else {
            uppercase(value)
        }
}
