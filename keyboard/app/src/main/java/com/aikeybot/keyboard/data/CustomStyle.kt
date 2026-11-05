package com.aikeybot.keyboard.data

/** Пользовательский стиль: название в списке стилей + промпт для LLM. */
data class CustomStyle(
    val title: String,
    val prompt: String
)
