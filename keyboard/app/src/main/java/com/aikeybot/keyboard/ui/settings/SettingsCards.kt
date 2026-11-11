package com.aikeybot.keyboard.ui.settings

import android.content.Intent
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.IncomingContextRepository
import com.aikeybot.keyboard.data.LanguagePacks
import com.aikeybot.keyboard.data.LanguagePackStore
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.ui.components.KeyboardHaptics
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.widget.Toast
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.model.LanguageLayouts
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

/** Общее состояние тумблеров, чтобы блок переключателей и карточки были синхронны. */
class SettingsUiState(settingsManager: SettingsManager) {
    var hapticEnabled by mutableStateOf(settingsManager.isHapticEnabled)
    var autoEmoji by mutableStateOf(settingsManager.isAutoEmojiEnabled)
    var swipeTyping by mutableStateOf(settingsManager.isSwipeTypingEnabled)
    var messageCapture by mutableStateOf(settingsManager.isMessageCaptureEnabled)
    var autocorrect by mutableStateOf(settingsManager.isAutocorrectEnabled)
    var textAutomation by mutableStateOf(settingsManager.isTextAutomationEnabled)
    var enabledLanguages by mutableStateOf(settingsManager.enabledLanguages)
    var tone by mutableStateOf(settingsManager.defaultTone)
    var searchEngine by mutableStateOf(settingsManager.searchEngine)
}

@Composable
fun ThemeCard(
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    isDark: Boolean
) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val options = listOf(
        "system" to UiStrings.themeSystem,
        "light" to UiStrings.themeLight,
        "dark" to UiStrings.themeDark
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(UiStrings.themeTitle, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                options.forEach { (value, label) ->
                    TextButton(
                        onClick = { onThemeModeChange(value) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text(
                            label,
                            fontSize = 11.sp,
                            fontWeight = if (themeMode == value) FontWeight.Bold else FontWeight.Normal,
                            color = if (themeMode == value) {
                                if (isDark) AiAccentLight else AiAccent
                            } else {
                                textColor.copy(alpha = 0.55f)
                            }
                        )
                    }
                }
            }
            Text(UiStrings.themeHint, color = textColor.copy(alpha = 0.55f), fontSize = 10.sp)
        }
    }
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
            TextButton(
                onClick = {
                    settingsManager.resetToggles()
                    state.hapticEnabled = settingsManager.isHapticEnabled
                    state.autoEmoji = settingsManager.isAutoEmojiEnabled
                    state.swipeTyping = settingsManager.isSwipeTypingEnabled
                    state.messageCapture = settingsManager.isMessageCaptureEnabled
                    state.autocorrect = settingsManager.isAutocorrectEnabled
                    state.textAutomation = settingsManager.isTextAutomationEnabled
                },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(UiStrings.resetSection, fontSize = 11.sp)
            }
            ToggleRow(
                label = UiStrings.autocorrect,
                subtitle = UiStrings.autocorrectHint,
                checked = state.autocorrect,
                textColor = textColor
            ) { enabled ->
                state.autocorrect = enabled
                settingsManager.isAutocorrectEnabled = enabled
            }
            ToggleRow(
                label = UiStrings.textAutomation,
                subtitle = UiStrings.textAutomationHint,
                checked = state.textAutomation,
                textColor = textColor
            ) { enabled ->
                state.textAutomation = enabled
                settingsManager.isTextAutomationEnabled = enabled
            }
            ToggleRow(
                label = UiStrings.messageCapture,
                subtitle = UiStrings.messageCaptureHint,
                checked = state.messageCapture,
                textColor = textColor
            ) { enabled ->
                state.messageCapture = enabled
                settingsManager.isMessageCaptureEnabled = enabled
                // Выключили — сразу забываем всё, что успели прочитать.
                if (!enabled) IncomingContextRepository.clear()
            }
        }
    }
}

/**
 * Гармошка для крупных блоков настроек.
 *
 * Свёрнутый блок показывает только заголовок и краткую сводку, поэтому экран
 * настроек не превращается в простыню. Состояние запоминается в настройках.
 */
@Composable
fun CollapsibleSection(
    id: String,
    title: String,
    summary: String? = null,
    settingsManager: SettingsManager,
    isDark: Boolean,
    defaultExpanded: Boolean = false,
    onReset: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val textColor = if (isDark) DarkKeyText else LightKeyText
    var expanded by remember { mutableStateOf(settingsManager.isSectionExpanded(id, defaultExpanded)) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    expanded = !expanded
                    settingsManager.setSectionExpanded(id, expanded)
                }
                .padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AiAccent
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        summary,
                        fontSize = 11.sp,
                        color = textColor.copy(alpha = 0.6f)
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = AiAccent
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
                if (onReset != null) {
                    TextButton(
                        onClick = onReset,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(UiStrings.resetSection, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/** Языки, словари которых уже лежат в APK. Для остальных словарь скачивается. */
private val BUNDLED_DICTIONARY_LANGUAGES = setOf("ru", "en")

/** Карточка выбора языков ввода: глобус листает только включённые. */
@Composable
fun LanguagesCard(state: SettingsUiState, settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(LanguagePackStore.installed(context.filesDir)) }
    var busyLanguage by remember { mutableStateOf<String?>(null) }

    fun download(language: String) {
        busyLanguage = language
        scope.launch {
            val knownEtag = LanguagePackStore.readEtag(context.filesDir, language)
            val result = ApiClient.downloadLanguagePack(language, knownEtag)
            busyLanguage = null
            result.fold(
                onSuccess = { pack ->
                    if (pack.notModified) {
                        Toast.makeText(context, UiStrings.dictionaryUpToDate, Toast.LENGTH_SHORT).show()
                    } else {
                        val saved = LanguagePackStore.save(
                            context.filesDir,
                            language,
                            pack.text,
                            pack.etag
                        )
                        if (saved) {
                            LanguagePacks.forget(language)
                            installed = LanguagePackStore.installed(context.filesDir)
                            Toast.makeText(
                                context,
                                UiStrings.dictionaryDownloaded,
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                UiStrings.dictionaryFailed,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                onFailure = {
                    Toast.makeText(context, UiStrings.dictionaryFailed, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    fun remove(language: String) {
        LanguagePackStore.delete(context.filesDir, language)
        LanguagePacks.forget(language)
        installed = LanguagePackStore.installed(context.filesDir)
        Toast.makeText(context, UiStrings.dictionaryRemoved, Toast.LENGTH_SHORT).show()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                UiStrings.languagesHint,
                fontSize = 11.sp,
                color = textColor.copy(alpha = 0.6f)
            )
            LanguageLayouts.all.forEach { language ->
                val checked = language.id in state.enabledLanguages
                ToggleRow(
                    label = language.title,
                    checked = checked,
                    textColor = textColor
                ) { enabled ->
                    // Последний включённый язык выключить нельзя — иначе нечего листать.
                    if (!enabled && state.enabledLanguages.size <= 1) return@ToggleRow
                    val updated = if (enabled) {
                        state.enabledLanguages + language.id
                    } else {
                        state.enabledLanguages - language.id
                    }
                    state.enabledLanguages = updated
                    settingsManager.enabledLanguages = updated
                }
                if (language.id !in BUNDLED_DICTIONARY_LANGUAGES) {
                    DictionaryRow(
                        installed = language.id in installed,
                        busy = busyLanguage == language.id,
                        textColor = textColor,
                        onDownload = { download(language.id) },
                        onUpdate = { download(language.id) },
                        onRemove = { remove(language.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DictionaryRow(
    installed: Boolean,
    busy: Boolean,
    textColor: Color,
    onDownload: () -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = when {
                busy -> UiStrings.dictionaryLoading
                installed -> UiStrings.dictionaryInstalled
                else -> UiStrings.dictionaryMissing
            },
            fontSize = 11.sp,
            color = textColor.copy(alpha = 0.6f),
            modifier = Modifier.weight(1f)
        )
        if (installed) {
            TextButton(onClick = onUpdate, enabled = !busy) {
                Text(UiStrings.dictionaryUpdate, fontSize = 12.sp)
            }
            TextButton(onClick = onRemove, enabled = !busy) {
                Text(UiStrings.dictionaryRemove, fontSize = 12.sp)
            }
        } else {
            TextButton(onClick = onDownload, enabled = !busy) {
                Text(UiStrings.dictionaryDownload, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    textColor: Color,
    subtitle: String? = null,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp, color = textColor)
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = textColor.copy(alpha = 0.6f)
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun HapticsCard(state: SettingsUiState, settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val context = LocalContext.current
    var strength by remember { mutableStateOf(settingsManager.hapticStrength.toFloat()) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        // Короткое превью: сила и длительность зависят от ступени.
                        KeyboardHaptics.preview(context, rounded)
                    }
                },
                valueRange = 1f..3f,
                steps = 1
            )
        }
    }
}

/**
 * Единый блок «тариф и подписка»: текущий план, срок действия, переключатель
 * владельца (PRO/START), кнопка оформления и вход в экран подписки.
 *
 * Раньше это были две карточки, которые дублировали друг друга, а кнопка
 * «Перейти на PRO» вела в бота — теперь она открывает экран подписки.
 */
@Composable
fun TariffCard(
    settingsManager: SettingsManager,
    isDark: Boolean,
    tier: String,
    isOwner: Boolean,
    isBusy: Boolean,
    onToggleTier: (String) -> Unit,
    onOpenSubscription: () -> Unit
) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val pro = tier == "pro"
    val proUntil = settingsManager.proUntil

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(UiStrings.tariffCurrent, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
                    Text(
                        text = if (pro) UiStrings.tariffPro else UiStrings.tariffStart,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (pro) AiAccent else SuccessGreen
                    )
                    if (pro && proUntil.isNotBlank()) {
                        Text(
                            text = UiStrings.subscriptionUntil(proUntil.take(10)),
                            fontSize = 11.sp,
                            color = textColor.copy(alpha = 0.6f)
                        )
                    }
                }

                when {
                    // Устройство владельца: постоянный переключатель PRO/START.
                    isOwner -> Button(
                        onClick = { onToggleTier(if (pro) "start" else "pro") },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (pro) SuccessGreen else AiAccent
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (pro) UiStrings.enableStart else UiStrings.enablePro, fontSize = 12.sp)
                    }

                    // Остальные устройства: подписка на устройство.
                    !pro -> Button(
                        onClick = onOpenSubscription,
                        colors = ButtonDefaults.buttonColors(containerColor = AiAccent),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(UiStrings.goPro, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    else -> Text(
                        text = UiStrings.activeUnlimited,
                        fontSize = 12.sp,
                        color = SuccessGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            HorizontalDivider(color = textColor.copy(alpha = 0.1f))

            Text(
                text = if (pro) UiStrings.proBenefits else UiStrings.startBenefits,
                fontSize = 11.sp,
                color = textColor.copy(alpha = 0.7f)
            )

            Text(
                text = UiStrings.subscriptionHint,
                fontSize = 11.sp,
                color = textColor.copy(alpha = 0.6f)
            )

            // ID устройства — отдельной строкой: длинный хеш в одном Row с кнопкой
            // растягивал кнопку в узкую колонку и раздувал карточку по высоте.
            if (isOwner) {
                Text(
                    text = "${UiStrings.deviceIdLabel}: ${settingsManager.deviceId}",
                    fontSize = 9.sp,
                    color = textColor.copy(alpha = 0.45f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpenSubscription) {
                    Text(UiStrings.subscriptionTitle, fontSize = 12.sp)
                }
            }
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
