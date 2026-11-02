package com.aikeybot.keyboard.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Внутрипроцессный репозиторий для передачи контекста входящих сообщений
 * между MessengerAccessibilityService и клавиатурой AiKeyBoardService
 * без перезаписи системного буфера обмена пользователя.
 */
object IncomingContextRepository {
    private val _incomingText = MutableStateFlow<String?>(null)
    val incomingText: StateFlow<String?> = _incomingText.asStateFlow()

    fun updateContext(text: String?) {
        if (!text.isNullOrBlank() && text != _incomingText.value) {
            _incomingText.value = text
        }
    }

    fun clear() {
        _incomingText.value = null
    }
}
