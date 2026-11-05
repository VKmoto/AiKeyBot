package com.aikeybot.keyboard.accessibility

/**
 * Плоское описание accessibility-узла без Android-зависимостей.
 * Нужно, чтобы логику «сообщение или меню/кнопка» можно было покрыть unit-тестами.
 */
data class MessageNode(
    val className: String,
    val text: String?,
    val isClickable: Boolean,
    val isCheckable: Boolean,
    val isEditable: Boolean,
    val parentClickable: Boolean,
    val parentClassName: String,
    val insideScrollableList: Boolean,
    val widthPx: Int = 0,
    val screenWidthPx: Int = 0
)

/**
 * Чистый фильтр: сообщение vs пункт меню/кнопка/служебная подпись.
 *
 * Сообщением считается TextView внутри прокручиваемого списка, НЕ кнопка/меню
 * (не кликабельный сам и не в кликабельном контейнере), без таймстемпов/дат.
 */
object MessageNodeFilter {

    fun isMessage(node: MessageNode): Boolean {
        val text = node.text?.trim()
        if (text.isNullOrBlank() || text.length < 2) return false

        if (!node.className.contains("TextView", ignoreCase = true)) return false
        if (node.className.contains("EditText", ignoreCase = true)) return false
        if (node.className.contains("Button", ignoreCase = true)) return false

        if (node.isCheckable || node.isEditable) return false

        if (!node.insideScrollableList) return false
        if (isServiceLabel(text)) return false

        // Строки меню/настроек обычно во всю ширину; пузырь сообщения — уже.
        // Кликабельность не проверяем: пузыри в мессенджерах часто кликабельны
        // (контекстное меню/выделение), и раньше это отсекало все сообщения.
        if (node.screenWidthPx > 0 && node.widthPx >= (node.screenWidthPx * 0.93f)) return false

        return true
    }

    fun isServiceLabel(text: String): Boolean {
        // Таймстемпы: 12:34, 12.34, 12:34:56
        if (text.matches(Regex("^\\d{1,2}[:.]\\d{2}([:.]\\d{2})?$"))) return true
        val lower = text.lowercase()
        return lower == "сегодня" || lower == "вчера" ||
            lower == "today" || lower == "yesterday"
    }
}
