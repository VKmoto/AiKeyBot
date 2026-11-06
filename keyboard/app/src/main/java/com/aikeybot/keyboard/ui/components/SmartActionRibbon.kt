package com.aikeybot.keyboard.ui.components

import com.aikeybot.keyboard.ui.UiStrings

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
import com.aikeybot.keyboard.model.SourceSelection
import com.aikeybot.keyboard.model.SourceType
import com.aikeybot.keyboard.ui.theme.*

/**
 * Верхняя лента действий. Показывается только когда в нижней ленте выбран источник
 * (буфер/поле ввода/сообщение) — действия применяются к выбранному источнику.
 */
@Composable
fun SmartActionRibbon(
    isLoadingAi: Boolean,
    onFixSpelling: () -> Unit,
    onTranslateClick: () -> Unit,
    onToneClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onWebSearch: () -> Unit,
    onPlacesClick: () -> Unit,
    onSmartReply: () -> Unit,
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
            ActionChip(
                icon = "✨",
                label = UiStrings.fix,
                accentColor = AiAccent,
                onClick = onFixSpelling,
                isDark = isDark
            )
        }

        ActionChip(
            icon = "💡",
            label = UiStrings.smartReply,
            accentColor = SuccessGreen,
            onClick = onSmartReply,
            isDark = isDark
        )

        ActionChip(
            icon = "🔍",
            label = UiStrings.webSearch,
            accentColor = SearchBlue,
            onClick = onWebSearch,
            isDark = isDark
        )

        ActionChip(
            icon = "📍",
            label = UiStrings.place,
            accentColor = Color(0xFF10B981),
            onClick = onPlacesClick,
            isDark = isDark
        )

        ActionChip(
            icon = "🌐",
            label = UiStrings.translate,
            accentColor = Color(0xFF3B82F6),
            onClick = onTranslateClick,
            isDark = isDark
        )

        ActionChip(
            icon = "🎭",
            label = UiStrings.style,
            accentColor = Color(0xFFEC4899),
            onClick = onToneClick,
            isDark = isDark
        )

        ActionChip(
            icon = "😊",
            label = UiStrings.emoji,
            accentColor = Color(0xFFF59E0B),
            onClick = onEmojiClick,
            isDark = isDark
        )

        ActionChip(
            icon = "⚙️",
            label = UiStrings.settings,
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
 * Нижняя лента источников. Всегда видна. Порядок:
 * [📋 буфер] → [✏️ поле ввода] → [💬 захваченные сообщения] → [🎙 голос] (самый правый).
 * Тап по текстовому источнику выбирает его (подсветка) — появляется верхняя лента.
 */
@Composable
fun IncomingSourcesStrip(
    clipboardSnippet: String?,
    inputSnippet: String?,
    messages: List<String>,
    selectedSource: SourceSelection?,
    isRecordingVoice: Boolean,
    onSelect: (SourceSelection) -> Unit,
    onVoiceClick: () -> Unit,
    isDark: Boolean = isSystemInDarkTheme(),
    onTemplateClick: () -> Unit = {}
) {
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
        // 1. Буфер обмена — всегда первый.
        SourceChip(
            icon = "📋",
            text = clipboardSnippet?.takeIf { it.isNotBlank() } ?: UiStrings.bufferEmpty,
            selected = selectedSource?.type == SourceType.CLIPBOARD,
            enabled = !clipboardSnippet.isNullOrBlank(),
            isDark = isDark,
            onClick = {
                clipboardSnippet?.takeIf { it.isNotBlank() }?.let {
                    onSelect(SourceSelection(SourceType.CLIPBOARD, it))
                }
            }
        )

        // 2. Текст в поле ввода до курсора.
        SourceChip(
            icon = "✏️",
            text = inputSnippet?.takeIf { it.isNotBlank() } ?: UiStrings.inputField,
            selected = selectedSource?.type == SourceType.INPUT,
            enabled = !inputSnippet.isNullOrBlank(),
            isDark = isDark,
            onClick = {
                inputSnippet?.takeIf { it.isNotBlank() }?.let {
                    onSelect(SourceSelection(SourceType.INPUT, it))
                }
            }
        )

        // 3. Захваченные сообщения.
        messages.forEach { message ->
            SourceChip(
                icon = "💬",
                text = message,
                selected = selectedSource?.type == SourceType.CAPTURE && selectedSource?.text == message,
                enabled = true,
                isDark = isDark,
                onClick = { onSelect(SourceSelection(SourceType.CAPTURE, message)) }
            )
        }

        // 4. Шаблоны: заменить набранную команду (/crypto, свои шаблоны).
        SourceChip(
            icon = "📄",
            text = UiStrings.template,
            selected = false,
            enabled = true,
            isDark = isDark,
            onClick = onTemplateClick
        )

        // 5. Голос — самый правый: аудио как источник текста.
        SourceChip(
            icon = if (isRecordingVoice) "⏹" else "🎙",
            text = if (isRecordingVoice) UiStrings.recordingShort else UiStrings.voice,
            selected = isRecordingVoice,
            enabled = true,
            isDark = isDark,
            onClick = onVoiceClick
        )
    }
}

/**
 * Строка подсказок слов (как в Gboard). Показывается, когда верхняя лента скрыта
 * (ничего не выбрано в нижней ленте), и обновляется по мере ввода.
 */
@Composable
fun SuggestionStrip(
    suggestions: List<String>,
    onSuggestion: (String) -> Unit,
    isDark: Boolean = isSystemInDarkTheme()
) {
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
        suggestions.forEach { word ->
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (isDark) DarkKeyBackground else LightKeyBackground)
                    .clickable { onSuggestion(word) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = word,
                    fontSize = 13.sp,
                    color = SuccessGreen,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun SourceChip(
    icon: String,
    text: String,
    selected: Boolean,
    enabled: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val contentColor = when {
        selected -> AiAccent
        !enabled -> (if (isDark) DarkKeyText else LightKeyText).copy(alpha = 0.4f)
        else -> SuccessGreen
    }
    Row(
        modifier = Modifier
            .height(30.dp)
            .widthIn(max = 190.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(
                if (selected) AiAccent.copy(alpha = 0.22f)
                else if (isDark) DarkKeyBackground else LightKeyBackground
            )
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = "$icon ", fontSize = 12.sp)
        Text(
            text = if (text.length > 24) text.take(24) + "…" else text,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = contentColor,
            fontWeight = FontWeight.Medium
        )
    }
}
