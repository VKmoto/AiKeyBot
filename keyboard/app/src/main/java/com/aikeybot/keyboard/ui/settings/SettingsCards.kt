package com.aikeybot.keyboard.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalContext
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
                        // Пишем только когда ступень действительно изменилась:
                        // слайдер шлёт события на каждый пиксель перетаскивания.
                        val rounded = it.toInt()
                        if (rounded != settingsManager.hapticStrength) {
                            settingsManager.hapticStrength = rounded
                        }
                    },
                    valueRange = 1f..3f,
                    steps = 1
                )
            }
        }
    }
}

@Composable
fun SubscriptionCard(settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val context = LocalContext.current
    val proUntil = settingsManager.proUntil

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = UiStrings.subscriptionTitle,
                        fontSize = 14.sp,
                        color = textColor
                    )
                    Text(
                        text = if (proUntil.isNotBlank()) {
                            UiStrings.subscriptionUntil(proUntil.take(10))
                        } else {
                            UiStrings.subscriptionInactive
                        },
                        fontSize = 12.sp,
                        color = if (proUntil.isNotBlank()) SuccessGreen else textColor.copy(alpha = 0.6f)
                    )
                }
                TextButton(onClick = {
                    context.startActivity(Intent(context, SubscriptionActivity::class.java))
                }) {
                    Text(UiStrings.subscriptionOpen, fontSize = 12.sp)
                }
            }
            Text(
                UiStrings.subscriptionHint,
                fontSize = 11.sp,
                color = textColor.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun TemplatesCard(isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = UiStrings.templatesTitle,
                    fontSize = 14.sp,
                    color = textColor,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    context.startActivity(Intent(context, TemplatesActivity::class.java))
                }) {
                    Text(UiStrings.templatesOpen, fontSize = 12.sp)
                }
            }
            Text(
                UiStrings.templatesHint,
                fontSize = 11.sp,
                color = textColor.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun AiToneCard(settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val context = LocalContext.current
    var searchEngine by remember { mutableStateOf(settingsManager.searchEngine) }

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
                    UiStrings.myStyles,
                    fontSize = 14.sp,
                    color = textColor,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    context.startActivity(Intent(context, CustomStylesActivity::class.java))
                }) {
                    Text(UiStrings.openStyles, fontSize = 12.sp)
                }
            }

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
