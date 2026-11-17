package com.aikeybot.keyboard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.CustomStyle
import com.aikeybot.keyboard.model.*
import com.aikeybot.keyboard.network.PlaceOption
import com.aikeybot.keyboard.swipe.SwipeGeometry
import com.aikeybot.keyboard.swipe.SwipeGestureController
import com.aikeybot.keyboard.swipe.SwipeKey
import com.aikeybot.keyboard.swipe.SwipeTrailState
import com.aikeybot.keyboard.swipe.swipeInput
import com.aikeybot.keyboard.ui.components.*
import com.aikeybot.keyboard.ui.theme.AiAccent
import com.aikeybot.keyboard.ui.theme.AiAccentLight
import com.aikeybot.keyboard.ui.theme.DarkBackground
import com.aikeybot.keyboard.ui.theme.LightBackground
import com.aikeybot.keyboard.ui.theme.SearchBlue

/** Высота ряда: видимая кнопка ~38dp, промежуток между рядами ~4dp. */
private val KEY_ROW_HEIGHT = 42.dp
// Нижний ряд с пробелом: чуть отступаем от букв и от края экрана.
private val BOTTOM_ROW_TOP_GAP = 5.dp
private val KEYBOARD_BOTTOM_GAP = 12.dp

@Composable
fun KeyboardMainView(
    layoutType: KeyboardLayoutType,
    shiftState: ShiftState,
    clipboardSnippet: String?,
    inputSnippet: String? = null,
    suggestions: List<String> = emptyList(),
    onSuggestionClick: (String) -> Unit = {},
    incomingMessages: List<String> = emptyList(),
    selectedSource: SourceSelection? = null,
    isLoadingAi: Boolean,
    isRecordingVoice: Boolean,
    activeSheet: ModalSheetType,
    onKeyPress: (KeyModel) -> Unit,
    onKeyLongPress: ((KeyModel) -> Unit)? = null,
    onFixSpelling: () -> Unit,
    onVoiceToggle: () -> Unit,
    onOpenTranslateSheet: () -> Unit,
    onOpenToneSheet: () -> Unit,
    onWebSearch: () -> Unit,
    onPlacesClick: () -> Unit = {},
    onSmartReply: () -> Unit,
    onSelectSource: (SourceSelection) -> Unit,
    onEmojiSelected: (String) -> Unit,
    onTemplateClick: () -> Unit = {},
    swipeController: SwipeGestureController? = null,
    onSwipeGeometry: ((List<SwipeKey>) -> Unit)? = null,
    onSwipeDecoded: ((List<String>) -> Unit)? = null,
    onCloseSheet: () -> Unit,
    onToneSelected: (String) -> Unit,
    onLanguageSelected: (String) -> Unit,
    onReplySelected: (String) -> Unit,
    onPlaceSelected: (PlaceOption) -> Unit = {},
    isHapticEnabled: Boolean = true,
    hapticStrength: Int = 2,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
    customStyles: List<CustomStyle> = emptyList(),
    toneUsage: Map<String, Int> = emptyMap(),
    languageUsage: Map<String, Int> = emptyMap(),
    symbolVariants: List<String> = emptyList(),
    onSymbolVariant: (String) -> Unit = {},
    onCursorMove: (Int) -> Unit = {}
) {
    val rows = remember(layoutType) { KeyboardLayoutProvider.layoutFor(layoutType) }
    // След пальца во время свайпа: цвет как у подсказки-глобуса на пробеле.
    val swipeTrail = remember { SwipeTrailState() }
    val suppressSwipeTrail = remember { mutableStateOf(false) }
    val swipeTrailColor = (if (isDark) AiAccentLight else SearchBlue).copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isDark) DarkBackground else LightBackground)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Верхняя зона всегда на месте: подсказки, действия или пусто.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (symbolVariants.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        symbolVariants.forEach { variant ->
                            TextButton(onClick = { onSymbolVariant(variant) }) {
                                Text(variant, fontSize = 20.sp)
                            }
                        }
                    }
                } else if (selectedSource == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SuggestionStrip(
                            suggestions = suggestions,
                            onSuggestion = onSuggestionClick,
                            isDark = isDark,
                            modifier = Modifier.weight(1f)
                        )
                        // Шаблоны остаются доступны даже без выбранного источника:
                        // команда ищется в поле ввода, а если её там нет — в источнике.
                        ActionChip(
                            icon = "📄",
                            label = UiStrings.template,
                            accentColor = AiAccent,
                            onClick = onTemplateClick,
                            isDark = isDark
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                } else {
                    SmartActionRibbon(
                        isLoadingAi = isLoadingAi,
                        onFixSpelling = onFixSpelling,
                        onTranslateClick = onOpenTranslateSheet,
                        onToneClick = onOpenToneSheet,
                        onTemplateClick = onTemplateClick,
                        onWebSearch = onWebSearch,
                        onPlacesClick = onPlacesClick,
                        onSmartReply = onSmartReply,
                        isDark = isDark
                    )
                }
            }

            // Нижняя лента источников: буфер, поле ввода, сообщения, шаблоны, голос (справа).
            IncomingSourcesStrip(
                clipboardSnippet = clipboardSnippet,
                inputSnippet = inputSnippet,
                messages = incomingMessages,
                selectedSource = selectedSource,
                isRecordingVoice = isRecordingVoice,
                onSelect = onSelectSource,
                onVoiceClick = onVoiceToggle,
                isDark = isDark
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Зона 3: Сетка клавиш (Key Matrix)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp)
                    .onGloballyPositioned { coordinates ->
                        onSwipeGeometry?.invoke(
                            SwipeGeometry.buildKeys(
                                rows = rows,
                                widthPx = coordinates.size.width.toFloat(),
                                heightPx = coordinates.size.height.toFloat()
                            )
                        )
                    }
                    .swipeInput(
                        swipeController,
                        onSwipeDecoded,
                        swipeTrail,
                        trailEnabled = { !suppressSwipeTrail.value }
                    )
            ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                rows.forEach { rowKeys ->
                    val compactBottomRow = rowKeys.any { it.action == KeyAction.SPACE }
                    if (compactBottomRow) {
                        Spacer(modifier = Modifier.height(BOTTOM_ROW_TOP_GAP))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(KEY_ROW_HEIGHT),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rowKeys.forEach { key ->
                            val letter = if (shiftState != ShiftState.OFF && key.primaryText.length == 1) {
                                key.primaryText.uppercase()
                            } else {
                                key.primaryText
                            }

                            KeyButton(
                                key = key,
                                displayLetter = letter,
                                onKeyPress = onKeyPress,
                                onKeyLongPress = onKeyLongPress,
                                isHapticEnabled = isHapticEnabled,
                                hapticStrength = hapticStrength,
                                modifier = Modifier.weight(key.weight),
                                isDark = isDark,
                                letterFontSize = if (layoutType == KeyboardLayoutType.RU) 23.sp else 22.sp,
                                capsLock = shiftState == ShiftState.CAPS_LOCK,
                                fillHeight = !compactBottomRow,
                                onSpaceSwipe = onCursorMove,
                                onSpaceSwipeStart = {
                                    suppressSwipeTrail.value = true
                                    swipeController?.cancel()
                                    swipeTrail.clear()
                                },
                                onSpaceSwipeEnd = {
                                    suppressSwipeTrail.value = false
                                    swipeTrail.clear()
                                }
                            )
                        }
                    }
                }
            }
            // След пальца поверх клавиш: прозрачный, исчезает при завершении жеста.
            SwipeTrailOverlay(
                trail = swipeTrail,
                color = swipeTrailColor,
                modifier = Modifier.matchParentSize()
            )
            }

            Spacer(modifier = Modifier.height(KEYBOARD_BOTTOM_GAP))
        }

        // Всплывающая компактная модальная шторка (Tone, Translate, Smart Reply)
        AnimatedVisibility(
            visible = activeSheet !is ModalSheetType.None,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            KeyboardActionSheet(
                sheetType = activeSheet,
                onClose = onCloseSheet,
                onToneSelected = onToneSelected,
                onLanguageSelected = onLanguageSelected,
                onReplySelected = onReplySelected,
                onEmojiSelected = onEmojiSelected,
                onPlaceSelected = onPlaceSelected,
                isDark = isDark,
                customStyles = customStyles,
                toneUsage = toneUsage,
                languageUsage = languageUsage
            )
        }
    }
}
