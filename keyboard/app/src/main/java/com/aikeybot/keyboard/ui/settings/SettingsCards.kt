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
import com.aikeybot.keyboard.ui.theme.*

@Composable
fun HapticsCard(settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    var enabled by remember { mutableStateOf(settingsManager.isHapticEnabled) }
    var strength by remember { mutableStateOf(settingsManager.hapticStrength.toFloat()) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Виброотклик при нажатии клавиш",
                    fontSize = 14.sp,
                    color = textColor,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        settingsManager.isHapticEnabled = it
                    }
                )
            }

            if (enabled) {
                Text("Сила вибрации:", fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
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
    var autoEmoji by remember { mutableStateOf(settingsManager.isAutoEmojiEnabled) }
    var searchEngine by remember { mutableStateOf(settingsManager.searchEngine) }
    var swipeTyping by remember { mutableStateOf(settingsManager.isSwipeTypingEnabled) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Авто-эмодзи при диктовке (Whisper)",
                    fontSize = 14.sp,
                    color = textColor,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = autoEmoji,
                    onCheckedChange = {
                        autoEmoji = it
                        settingsManager.isAutoEmojiEnabled = it
                    }
                )
            }

            CustomPromptField(settingsManager)

            Text("Поисковик для кнопки «Найти в интернете»:", fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Свайп-набор (скольжение по клавишам)",
                    fontSize = 14.sp,
                    color = textColor,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = swipeTyping,
                    onCheckedChange = {
                        swipeTyping = it
                        settingsManager.isSwipeTypingEnabled = it
                    }
                )
            }
        }
    }
}

@Composable
private fun CustomPromptField(settingsManager: SettingsManager) {
    var text by remember { mutableStateOf(settingsManager.customTonePrompt) }
    val focusManager = LocalFocusManager.current

    // Никаких корутин и записей на каждое нажатие: сохраняем при потере фокуса/Done.
    fun save() {
        val value = text.take(500)
        if (value != settingsManager.customTonePrompt) {
            settingsManager.customTonePrompt = value
        }
    }

    DisposableEffect(Unit) {
        onDispose { save() }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { if (it.length <= 500) text = it },
        label = { Text("Кастомный промпт для стиля (опционально)") },
        placeholder = { Text("Например: Отвечай саркастично, но с юмором") },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (!it.isFocused) save() },
        maxLines = 2,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            save()
            focusManager.clearFocus()
        })
    )
}
