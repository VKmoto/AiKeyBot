package com.aikeybot.keyboard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.aikeybot.keyboard.model.*
import com.aikeybot.keyboard.network.PlaceOption
import com.aikeybot.keyboard.swipe.SwipeGeometry
import com.aikeybot.keyboard.swipe.SwipeGestureController
import com.aikeybot.keyboard.swipe.SwipeKey
import com.aikeybot.keyboard.swipe.swipeInput
import com.aikeybot.keyboard.ui.components.*
import com.aikeybot.keyboard.ui.theme.DarkBackground
import com.aikeybot.keyboard.ui.theme.LightBackground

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
    onOpenSettings: () -> Unit,
    onWebSearch: () -> Unit,
    onPlacesClick: () -> Unit = {},
    onSmartReply: () -> Unit,
    onSelectSource: (SourceSelection) -> Unit,
    onEmojiClick: () -> Unit,
    onEmojiSelected: (String) -> Unit,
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
    customToneTitle: String = "",
    customTonePrompt: String = "",
    toneUsage: Map<String, Int> = emptyMap(),
    languageUsage: Map<String, Int> = emptyMap()
) {
    val rows = remember(layoutType) {
        when (layoutType) {
            KeyboardLayoutType.RU -> KeyboardLayoutProvider.ruLayout
            KeyboardLayoutType.EN -> KeyboardLayoutProvider.enLayout
            KeyboardLayoutType.SYMBOLS -> KeyboardLayoutProvider.symbolsLayout
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isDark) DarkBackground else LightBackground)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Пока верхняя лента скрыта — показываем подсказки слов по мере ввода.
            AnimatedVisibility(
                visible = selectedSource == null && suggestions.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                SuggestionStrip(
                    suggestions = suggestions,
                    onSuggestion = onSuggestionClick,
                    isDark = isDark
                )
            }

            // Верхняя лента появляется только при выбранном источнике (плавный выезд).
            AnimatedVisibility(
                visible = selectedSource != null,
                enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut()
            ) {
                SmartActionRibbon(
                    isLoadingAi = isLoadingAi,
                    onFixSpelling = onFixSpelling,
                    onTranslateClick = onOpenTranslateSheet,
                    onToneClick = onOpenToneSheet,
                    onOpenSettings = onOpenSettings,
                    onWebSearch = onWebSearch,
                    onPlacesClick = onPlacesClick,
                    onSmartReply = onSmartReply,
                    onEmojiClick = onEmojiClick,
                    isDark = isDark
                )
            }

            // Нижняя лента источников: буфер, поле ввода, сообщения, голос (справа).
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
            Column(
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
                    .swipeInput(swipeController, onSwipeDecoded)
            ) {
                rows.forEach { rowKeys ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        horizontalArrangement = Arrangement.Center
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
                                isDark = isDark
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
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
                customToneTitle = customToneTitle,
                customTonePrompt = customTonePrompt,
                toneUsage = toneUsage,
                languageUsage = languageUsage
            )
        }
    }
}
