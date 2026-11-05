package com.aikeybot.keyboard.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

/** Общее состояние тумблеров, чтобы блок переключателей и карточки были синхронны. */
class SettingsUiState(settingsManager: SettingsManager) {
    var hapticEnabled by mutableStateOf(settingsManager.isHapticEnabled)
    var autoEmoji by mutableStateOf(settingsManager.isAutoEmojiEnabled)
    var swipeTyping by mutableStateOf(settingsManager.isSwipeTypingEnabled)
}

@Composable
fun TogglesCard(state: SettingsUiState, settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleRow(UiStrings.hapticsLabel, state.hapticEnabled, textColor) {
                state.hapticEnabled = it
                settingsManager.isHapticEnabled = it
            }
            ToggleRow(UiStrings.autoEmoji, state.autoEmoji, textColor) {
                state.autoEmoji = it
                settingsManager.isAutoEmojiEnabled = it
            }
            ToggleRow(UiStrings.swipeTyping, state.swipeTyping, textColor) {
                state.swipeTyping = it
                settingsManager.isSwipeTypingEnabled = it
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, textColor: Color, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 14.sp,
            color = textColor,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun HapticsCard(state: SettingsUiState, settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    var strength by remember { mutableStateOf(settingsManager.hapticStrength.toFloat()) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!state.hapticEnabled) {
                Text(UiStrings.hapticsOff, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
            } else {
                Text(UiStrings.hapticsStrength, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
                Slider(
                    value = strength,
                    onValueChange = {
                        strength = it
                        settingsManager.hapticStrength = it.toInt()
                    },
                    valueRange = 1f..3f,
                    steps = 1
                )
            }
        }
    }
}

@Composable
fun AiToneCard(settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    var searchEngine by remember { mutableStateOf(settingsManager.searchEngine) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CustomStyleFields(settingsManager)

            Text(UiStrings.searchEngineLabel, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Яндекс" to "yandex", "Google" to "google", "DuckDuckGo" to "duckduckgo").forEach { (label, key) ->
                    val selected = searchEngine == key
                    Button(
                        onClick = {
                            searchEngine = key
                            settingsManager.searchEngine = key
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (selected) AiAccent else cardBg),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(label, fontSize = 12.sp, color = if (selected) Color.White else textColor)
                    }
                }
            }
        }
    }
}

/**
 * Пользовательский стиль: название + промпт. Добавляется в список стилей под названием.
 * Сохраняем при потере фокуса/Done/закрытии, без записи на каждое нажатие.
 */
@Composable
private fun CustomStyleFields(settingsManager: SettingsManager) {
    var title by remember { mutableStateOf(settingsManager.customToneTitle) }
    var prompt by remember { mutableStateOf(settingsManager.customTonePrompt) }
    val focusManager = LocalFocusManager.current

    fun save() {
        val newTitle = title.take(40)
        val newPrompt = prompt.take(500)
        if (newTitle != settingsManager.customToneTitle) settingsManager.customToneTitle = newTitle
        if (newPrompt != settingsManager.customTonePrompt) settingsManager.customTonePrompt = newPrompt
    }

    DisposableEffect(Unit) {
        onDispose { save() }
    }

    OutlinedTextField(
        value = title,
        onValueChange = { if (it.length <= 40) title = it },
        label = { Text(UiStrings.customStyleTitleLabel) },
        placeholder = { Text(UiStrings.customStyleTitlePlaceholder) },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (!it.isFocused) save() },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            save()
            focusManager.clearFocus()
        })
    )

    OutlinedTextField(
        value = prompt,
        onValueChange = { if (it.length <= 500) prompt = it },
        label = { Text(UiStrings.customPromptLabel) },
        placeholder = { Text(UiStrings.customPromptPlaceholder) },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (!it.isFocused) save() },
        maxLines = 2
    )
}
