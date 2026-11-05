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
    val screenWidthPx: Int = 0,
    /** Текст взят из contentDescription, а не из text (кастомная ячейка сообщения). */
    val fromContentDescription: Boolean = false
)

/**
 * Чистый фильтр: сообщение vs пункт меню/кнопка/служебная подпись.
 *
 * Сообщением считается текст внутри прокручиваемого списка, не кнопка/поле ввода.
 * Текст может приходить как из [MessageNode.text], так и из contentDescription —
 * кастомные ячейки мессенджеров часто отдают его только в contentDescription.
 */
object MessageNodeFilter {

    fun isMessage(node: MessageNode): Boolean {
        val text = node.text?.trim()
        if (text.isNullOrBlank() || text.length < 2) return false

        // Кнопки и поля ввода отбрасываем всегда.
        if (node.className.contains("Button", ignoreCase = true)) return false
        if (node.className.contains("EditText", ignoreCase = true)) return false
        if (node.isCheckable || node.isEditable) return false

        // Обычный текст должен быть TextView; contentDescription допускает
        // кастомные ViewGroup-ячейки (например, ChatMessageCell).
        if (!node.fromContentDescription && !node.className.contains("TextView", ignoreCase = true)) {
            return false
        }

        // Инлайн-кнопки: кликабельный узел внутри кликабельного контейнера.
        if (node.isClickable && node.parentClickable) return false

        if (!node.insideScrollableList) return false
        if (isServiceLabel(text)) return false

        return true
    }

    private val ACTION_PREFIXES = listOf(
        "ответить, ",
        "ответить: ",
        "reply, ",
        "reply: "
    )

    /** Убирает служебные префиксы TalkBack вроде «Ответить, ». */
    fun cleanText(raw: String): String {
        var text = raw.trim()
        for (prefix in ACTION_PREFIXES) {
            if (text.startsWith(prefix, ignoreCase = true)) {
                text = text.substring(prefix.length).trim()
            }
        }
        return text
    }

    fun isServiceLabel(text: String): Boolean {
        // Таймстемпы: 12:34, 12.34, 12:34:56
        if (text.matches(Regex("^\\d{1,2}[:.]\\d{2}([:.]\\d{2})?$"))) return true
        val lower = text.lowercase()
        if (lower == "сегодня" || lower == "вчера" || lower == "today" || lower == "yesterday") {
            return true
        }
        // Разделители истории, а не сообщения.
        if (lower.contains("непрочитанн") || lower.contains("unread")) return true
        if (lower.contains("новые сообщения") || lower.contains("new messages")) return true
        return false
    }
}
