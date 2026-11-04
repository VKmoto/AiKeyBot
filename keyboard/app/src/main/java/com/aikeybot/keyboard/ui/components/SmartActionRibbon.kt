package com.aikeybot.keyboard.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.ui.theme.*

@Composable
fun SmartActionRibbon(
    clipboardSnippet: String?,
    isLoadingAi: Boolean,
    isRecordingVoice: Boolean = false,
    onFixSpelling: () -> Unit,
    onVoiceClick: () -> Unit,
    onTranslateClick: () -> Unit,
    onToneClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onWebSearch: (String) -> Unit,
    onSmartReply: (String) -> Unit,
    onEmojiClick: () -> Unit,
    isDark: Boolean = isSystemInDarkTheme()
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(if (isDark) DarkBackground else LightBackground)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .horizontalScroll(scrollState),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Кнопка статуса / загрузки AI
        if (isLoadingAi) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AiAccent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = AiAccent,
                    strokeWidth = 2.dp
                )
            }
        } else {
            // Кнопка AI Исправления (Тариф Start: Безлимитно)
            ActionChip(
                icon = "✨",
                label = "Исправить текст",
                accentColor = AiAccent,
                onClick = onFixSpelling,
                isDark = isDark
            )
        }

        // Если в буфере есть скопированный текст из мессенджера — показываем умные чипы
        if (!clipboardSnippet.isNullOrBlank()) {
            ActionChip(
                icon = "💡",
                label = "Smart Reply",
                accentColor = SuccessGreen,
                onClick = { onSmartReply(clipboardSnippet) },
                isDark = isDark
            )

            ActionChip(
                icon = "🔍",
                label = "Найти в интернете",
                accentColor = SearchBlue,
                onClick = { onWebSearch(clipboardSnippet) },
                isDark = isDark
            )
        }

        // Базовые действия тулбара (с индикацией активной записи звука)
        ActionChip(
            icon = if (isRecordingVoice) "⏹" else "🎙",
            label = if (isRecordingVoice) "Запись... (стоп)" else "Голос (Whisper)",
            accentColor = if (isRecordingVoice) RecordingRed else AiAccentLight,
            onClick = onVoiceClick,
            isDark = isDark
        )

        ActionChip(
            icon = "🌐",
            label = "Перевод",
            accentColor = Color(0xFF3B82F6),
            onClick = onTranslateClick,
            isDark = isDark
        )

        ActionChip(
            icon = "🎭",
            label = "Стилизация",
            accentColor = Color(0xFFEC4899),
            onClick = onToneClick,
            isDark = isDark
        )

        ActionChip(
            icon = "😊",
            label = "Эмодзи",
            accentColor = Color(0xFFF59E0B),
            onClick = onEmojiClick,
            isDark = isDark
        )

        ActionChip(
            icon = "⚙️",
            label = "Настройки",
            accentColor = Color(0xFF9CA3AF),
            onClick = onOpenSettings,
            isDark = isDark
        )
    }
}

@Composable
fun ActionChip(
    icon: String,
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    isDark: Boolean
) {
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (isDark) DarkKeyBackground else LightKeyBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text = icon, fontSize = 14.sp)
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = accentColor
        )
    }
}

/**
 * Горизонтальная лента захваченных сообщений. Тап по чипсу выбирает его
 * (подсветка), после чего появляются действия для выбранного сообщения.
 */
@Composable
fun IncomingMessagesStrip(
    messages: List<String>,
    selectedMessage: String?,
    onSelect: (String) -> Unit,
    onActionReply: (String) -> Unit,
    onActionTranslate: (String) -> Unit,
    isDark: Boolean = isSystemInDarkTheme()
) {
    if (messages.isEmpty()) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(if (isDark) DarkBackground else LightBackground)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        messages.forEach { message ->
            val selected = message == selectedMessage
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        if (selected) AiAccent.copy(alpha = 0.22f)
                        else if (isDark) DarkKeyBackground else LightKeyBackground
                    )
                    .clickable { onSelect(message) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "💬 ", fontSize = 12.sp)
                Text(
                    text = if (message.length > 42) message.take(42) + "…" else message,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) AiAccent else SuccessGreen,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (selectedMessage != null) {
            ActionChip(
                icon = "💡",
                label = "Ответить",
                accentColor = SuccessGreen,
                onClick = { onActionReply(selectedMessage) },
                isDark = isDark
            )
            ActionChip(
                icon = "🌐",
                label = "Перевести",
                accentColor = Color(0xFF3B82F6),
                onClick = { onActionTranslate(selectedMessage) },
                isDark = isDark
            )
        }
    }
}
