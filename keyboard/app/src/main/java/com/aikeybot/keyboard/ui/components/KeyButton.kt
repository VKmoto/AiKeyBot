package com.aikeybot.keyboard.ui.components

import com.aikeybot.keyboard.ui.UiStrings

import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.abs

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
    letterFontSize: TextUnit = 18.sp,
    capsLock: Boolean = false,
    fillHeight: Boolean = true,
    onSpaceSwipe: ((Int) -> Unit)? = null,
    onSpaceSwipeStart: (() -> Unit)? = null,
    onSpaceSwipeEnd: (() -> Unit)? = null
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
        key.action == KeyAction.SHIFT && capsLock -> AiAccent.copy(alpha = 0.22f)
        isSpecial -> if (isDark) DarkSpecialKeyBackground else LightSpecialKeyBackground
        else -> if (isDark) DarkKeyBackground else LightKeyBackground
    }

    val textColor = when {
        key.action == KeyAction.SHIFT -> AiAccent
        else -> if (isDark) DarkKeyText else LightKeyText
    }

    // Свайп по пробелу двигает курсор. Порог и пауза не дают «улететь».
    val spaceSwipeModifier = if (key.action == KeyAction.SPACE && onSpaceSwipe != null) {
        Modifier.pointerInput(key, onSpaceSwipe) {
            var accumulated = 0f
            // 1/10 ширины пробела на символ, но без лимита на длину жеста:
            // сколько ведёт палец, столько и едет курсор.
            val stepPx = (size.width.toFloat() / 10f).coerceAtLeast(1f)
            detectHorizontalDragGestures(
                onDragStart = {
                    accumulated = 0f
                    onSpaceSwipeStart?.invoke()
                },
                onHorizontalDrag = { _, dragAmount ->
                    accumulated += dragAmount
                    if (abs(accumulated) >= stepPx) {
                        onSpaceSwipe?.invoke(if (accumulated > 0) 1 else -1)
                        accumulated = 0f
                    }
                },
                onDragEnd = {
                    accumulated = 0f
                    onSpaceSwipeEnd?.invoke()
                },
                onDragCancel = {
                    accumulated = 0f
                    onSpaceSwipeEnd?.invoke()
                }
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            // Обычные ряды заполняют высоту, нижний ряд с пробелом остаётся компактным.
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
            // Пробел выше остальных клавиш: на нём смайлик-подсказка долгого нажатия.
            .padding(horizontal = 1.5.dp, vertical = if (key.action == KeyAction.SPACE) 1.5.dp else 2.5.dp)
            .scale(scale)
            .shadow(
                elevation = if (isPressed) 0.5.dp else 2.dp,
                shape = RoundedCornerShape(8.dp),
                spotColor = if (isDark) DarkKeyShadow else LightKeyShadow
            )
            .background(color = keyBg, shape = RoundedCornerShape(8.dp))
            .then(spaceSwipeModifier)
            .pointerInput(key) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        if (isHapticEnabled) KeyboardHaptics.tap(view.context, hapticStrength)

                        // Для Backspace поддерживаем непрерывное удаление при зажатии
                        if (key.action == KeyAction.DELETE) {
                            onKeyPress(key)
                            val repeatJob = coroutineScope.launch {
                                delay(400)
                                while (isActive) {
                                    onKeyPress(key)
                                    if (isHapticEnabled) {
                                        KeyboardHaptics.tap(view.context, hapticStrength)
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
                                KeyboardHaptics.tap(view.context, hapticStrength)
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
            // ⇪ — Caps Lock включён долгим нажатием, ⇧ — обычный Shift.
            KeyAction.SHIFT -> if (capsLock) "⇪" else "⇧"
            KeyAction.ENTER -> "↵"
            KeyAction.SPACE -> " "
            else -> displayLetter.ifEmpty { key.primaryText }
        }

        // Второе действие клавиши — маленькой подсказкой в углу, как у Gboard:
        // «ё» у «е», «ъ» у «ь», запятая у точки, «/» у Enter, шестерёнка у глобуса.
        val secondValue: String? = when {
            key.action == KeyAction.SWITCH_LANGUAGE -> "⚙\uFE0E"
            key.action == KeyAction.SPACE -> null
            key.primaryText.equals("е", ignoreCase = true) && key.secondaryText.isNullOrEmpty() ->
                if (displayLetter.firstOrNull()?.isUpperCase() == true) "Ё" else "ё"
            !key.secondaryText.isNullOrEmpty() ->
                if (displayLetter.firstOrNull()?.isUpperCase() == true) {
                    key.secondaryText!!.uppercase()
                } else {
                    key.secondaryText
                }
            else -> null
        }

        if (key.action == KeyAction.SPACE) {
            // Подсказка долгого нажатия: смайлик в стиле нашего глобуса —
            // голубой и полупрозрачный, чтобы не спорить с текстом клавиш.
            SpaceHint(color = (if (isDark) AiAccentLight else SearchBlue).copy(alpha = 0.45f))
        } else {
            Text(
                text = label,
                color = textColor,
                // Enter крупнее, а «123»/«АБВ» — компактнее: иначе подпись
                // выходит за пределы невысокой кнопки. Глобус не трогаем.
                fontSize = when (key.action) {
                    KeyAction.ENTER -> 28.sp
                    KeyAction.SWITCH_TO_SYMBOLS, KeyAction.SWITCH_TO_LETTERS -> 16.sp
                    // Стрелка Shift чуть крупнее букв, чтобы её было видно на компактной кнопке.
                    KeyAction.SHIFT -> 25.sp
                    else -> letterFontSize
                },
                fontWeight = if (isSpecial || (key.action == KeyAction.SHIFT && capsLock)) {
                    FontWeight.Bold
                } else {
                    FontWeight.Normal
                }
            )
            if (secondValue != null) {
                // У глобуса шестерёнка — отдельный акцент: крупнее, контрастнее и в
                // правом нижнем углу, чтобы не тонуть в цветном эмодзи. Остальные
                // подсказки (ё, запятая) — маленькие в верхнем углу, как у Gboard.
                val isGlobe = key.action == KeyAction.SWITCH_LANGUAGE
                Text(
                    text = secondValue,
                    fontSize = if (isGlobe) 13.sp else 10.sp,
                    color = if (isGlobe) {
                        (if (isDark) DarkKeyText else LightKeyText).copy(alpha = 0.9f)
                    } else {
                        textColor.copy(alpha = 0.5f)
                    },
                    modifier = Modifier
                        .align(if (isGlobe) Alignment.BottomEnd else Alignment.TopEnd)
                        .padding(
                            top = if (isGlobe) 0.dp else 1.dp,
                            end = if (isGlobe) 1.dp else 2.dp
                        )
                )
            }
        }
    }
}

/** Голубой полупрозрачный смайлик на пробеле: круг-глобус, глаза и улыбка. */
@Composable
private fun SpaceHint(color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val radius = size.minDimension * 0.4f
        val center = Offset(size.width / 2f, size.height / 2f)
        val stroke = 1.4.dp.toPx()

        drawCircle(color = color, radius = radius, center = center, style = Stroke(width = stroke))
        drawCircle(
            color = color,
            radius = 1.5.dp.toPx(),
            center = Offset(center.x - radius * 0.36f, center.y - radius * 0.22f)
        )
        drawCircle(
            color = color,
            radius = 1.5.dp.toPx(),
            center = Offset(center.x + radius * 0.36f, center.y - radius * 0.22f)
        )
        drawArc(
            color = color,
            startAngle = 30f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.55f, center.y - radius * 0.2f),
            size = Size(radius * 1.1f, radius * 0.9f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}
