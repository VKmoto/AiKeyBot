package com.aikeybot.keyboard.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Одно захваченное сообщение из мессенджера.
 *
 * @param text          текст сообщения
 * @param appPackage    пакет приложения, откуда прочитано (для отладки/фильтрации)
 * @param timestamp     время захвата (ms epoch)
 * @param isIncoming    true — входящее (пузырь слева), false — исходящее (справа)
 */
data class CapturedMessage(
    val text: String,
    val appPackage: String,
    val timestamp: Long,
    val isIncoming: Boolean
)

/**
 * Внутрипроцессный репозиторий контекста диалога между MessengerAccessibilityService
 * и клавиатурой AiKeyBoardService. Не использует системный буфер обмена — всё живёт
 * только в памяти процесса приложения.
 *
 * Сервис захватывает ВСЕ сообщения и классифицирует их по позиции «пузыря»
 * (входящее слева / исходящее справа); клавиатура показывает список входящих
 * сообщений, из которого пользователь выбирает, на какое ответить.
 */
object IncomingContextRepository {

    private const val MAX_MESSAGES = 3

    private val _messages = MutableStateFlow<List<CapturedMessage>>(emptyList())
    val messages: StateFlow<List<CapturedMessage>> = _messages.asStateFlow()

    fun addMessage(message: CapturedMessage) {
        val trimmed = message.text.trim()
        if (trimmed.isBlank() || trimmed.length < 2) return
        // Дедуп по тексту в пределах буфера (защита от повторных событий Accessibility).
        if (_messages.value.any { it.text == trimmed }) return
        val normalized = message.copy(text = trimmed)
        _messages.value = (_messages.value + normalized).takeLast(MAX_MESSAGES)
    }

    /**
     * Полная замена буфера текущим срезом экрана. Так предыдущие сообщения
     * «затираются» новым захватом, а в ленте всегда актуальный контекст.
     */
    fun setMessages(messages: List<CapturedMessage>) {
        // Лента показывает только входящие. Если на экране их сейчас нет —
        // не затираем ранее захваченные, чтобы чипсы не пропадали при прокрутке.
        val incoming = messages.filter { it.isIncoming }
        if (incoming.isEmpty()) return

        // Для неизменившихся сообщений сохраняем прежний объект (и timestamp),
        // чтобы StateFlow не эмитил лишний раз при каждом периодическом скане.
        val existing = _messages.value.associateBy { it.text }
        val cleaned = incoming
            .map { msg ->
                val trimmed = msg.copy(text = msg.text.trim())
                existing[trimmed.text] ?: trimmed
            }
            .filter { it.text.length >= 2 }
            .distinctBy { it.text }
            .takeLast(MAX_MESSAGES)
        _messages.value = cleaned
    }

    /** Последние входящие сообщения (для выбора, на какое ответить). */
    fun incomingTexts(limit: Int = 5): List<String> =
        _messages.value.filter { it.isIncoming }.map { it.text }.takeLast(limit)

    fun clear() {
        _messages.value = emptyList()
    }
}