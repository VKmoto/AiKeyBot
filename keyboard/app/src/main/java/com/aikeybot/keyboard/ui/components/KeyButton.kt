package com.aikeybot.keyboard.ui.components

import com.aikeybot.keyboard.ui.UiStrings

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.model.KeyAction
import com.aikeybot.keyboard.model.KeyModel
import com.aikeybot.keyboard.ui.theme.*

import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun KeyButton(
    key: KeyModel,
    displayLetter: String,
    onKeyPress: (KeyModel) -> Unit,
    onKeyLongPress: ((KeyModel) -> Unit)? = null,
    isHapticEnabled: Boolean = true,
    hapticStrength: Int = 2,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
    letterFontSize: TextUnit = 18.sp
) {
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        label = "keyScale"
    )

    val isSpecial = key.action != KeyAction.NONE && key.action != KeyAction.SPACE

    val keyBg = when {
        isSpecial -> if (isDark) DarkSpecialKeyBackground else LightSpecialKeyBackground
        else -> if (isDark) DarkKeyBackground else LightKeyBackground
    }

    val textColor = when {
        key.action == KeyAction.SHIFT -> AiAccent
        else -> if (isDark) DarkKeyText else LightKeyText
    }

    Box(
        modifier = modifier
            .padding(horizontal = 1.5.dp, vertical = 5.dp)
            .scale(scale)
            // Тень у каждой клавиши — это отдельный слой (RenderNode) на каждый кадр,
            // а их на экране 33. Тонкий бордер даёт тот же «объём» без слоёв.
            .background(color = keyBg, shape = RoundedCornerShape(8.dp))
            .border(
                width = 1.dp,
                color = if (isDark) DarkKeyShadow.copy(alpha = 0.45f) else LightKeyShadow.copy(alpha = 0.35f),
                shape = RoundedCornerShape(8.dp)
            )
            .pointerInput(key) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        if (isHapticEnabled) {
                            val feedback = if (hapticStrength >= 2) {
                                HapticFeedbackConstants.KEYBOARD_TAP
                            } else {
                                HapticFeedbackConstants.VIRTUAL_KEY
                            }
                            view.performHapticFeedback(feedback)
                        }

                        // Для Backspace поддерживаем непрерывное удаление при зажатии
                        if (key.action == KeyAction.DELETE) {
                            onKeyPress(key)
                            val repeatJob = coroutineScope.launch {
                                delay(400)
                                while (isActive) {
                                    onKeyPress(key)
                                    if (isHapticEnabled && hapticStrength >= 2) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    }
                                    delay(50)
                                }
                            }
                            tryAwaitRelease()
                            repeatJob.cancel()
                        } else {
                            tryAwaitRelease()
                        }
                        isPressed = false
                    },
                    onTap = {
                        if (key.action != KeyAction.DELETE) {
                            onKeyPress(key)
                        }
                    },
                    onLongPress = {
                        if (key.action != KeyAction.DELETE) {
                            if (isHapticEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                            onKeyLongPress?.invoke(key)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val label = when (key.action) {
            KeyAction.DELETE -> "⌫"
            KeyAction.SHIFT -> "⇧"
            KeyAction.ENTER -> "↵"
            KeyAction.SPACE -> UiStrings.space
            else -> displayLetter.ifEmpty { key.primaryText }
        }

        Text(
            text = label,
            color = textColor,
            fontSize = if (key.action == KeyAction.SPACE) 13.sp else letterFontSize,
            fontWeight = if (isSpecial) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
