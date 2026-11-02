package com.aikeybot.keyboard.ui.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.model.KeyAction
import com.aikeybot.keyboard.model.KeyModel
import com.aikeybot.keyboard.ui.theme.*

@Composable
fun KeyButton(
    key: KeyModel,
    displayLetter: String,
    onKeyPress: (KeyModel) -> Unit,
    onKeyLongPress: ((KeyModel) -> Unit)? = null,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme()
) {
    val view = LocalView.current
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
            .padding(horizontal = 2.5.dp, vertical = 4.dp)
            .scale(scale)
            .shadow(
                elevation = if (isPressed) 0.5.dp else 2.dp,
                shape = RoundedCornerShape(8.dp),
                spotColor = if (isDark) DarkKeyShadow else LightKeyShadow
            )
            .background(color = keyBg, shape = RoundedCornerShape(8.dp))
            .pointerInput(key) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = {
                        onKeyPress(key)
                    },
                    onLongPress = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onKeyLongPress?.invoke(key)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val label = when (key.action) {
            KeyAction.DELETE -> "⌫"
            KeyAction.SHIFT -> "⇧"
            KeyAction.ENTER -> "↵"
            KeyAction.SPACE -> "Пробел"
            else -> displayLetter.ifEmpty { key.primaryText }
        }

        Text(
            text = label,
            color = textColor,
            fontSize = if (key.action == KeyAction.SPACE) 13.sp else 18.sp,
            fontWeight = if (isSpecial) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
