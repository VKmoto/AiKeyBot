package com.aikeybot.keyboard.ui.settings

import com.aikeybot.keyboard.model.LanguageLayouts
import com.aikeybot.keyboard.ui.UiStrings

import android.Manifest
import android.content.Intent
import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aikeybot.keyboard.AiKeyBoardService
import com.aikeybot.keyboard.accessibility.MessengerAccessibilityService
import com.aikeybot.keyboard.data.IntegrationStatus
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.network.ApiException
import com.aikeybot.keyboard.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Языки из системных настроек Android (для первого импорта). */
private fun systemLanguageCodes(): List<String> {
    val locales = LocaleList.getDefault()
    return (0 until locales.size()).map { locales.get(it).language }
}

/**
 * Полноценный экран настроек приложения клавиатуры
 */
class SettingsActivity : ComponentActivity() {

    private lateinit var settingsManager: SettingsManager

    // Шаг онбординга: 0 = микрофон, 1 = доступность, 2 = пройден.
    private var onboardingStep by mutableStateOf(2)

    private val requestAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            Toast.makeText(this, UiStrings.micGranted, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, UiStrings.micDenied, Toast.LENGTH_LONG).show()
        }
        // После ответа системы переходим к следующему шагу онбординга.
        if (onboardingStep == 0) onboardingStep = 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsManager = SettingsManager(this)
        settingsManager.importSystemLanguagesOnce(
            systemLanguageCodes(),
            LanguageLayouts.all.map { it.id }.toSet()
        )
        onboardingStep = if (settingsManager.isOnboardingShown) 2 else 0

        setContent {
            var themeMode by remember { mutableStateOf(settingsManager.themeMode) }
            val isDark = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            ApplySystemBars(isDark)
            var legalAccepted by remember { mutableStateOf(settingsManager.isLegalAccepted) }

            if (!legalAccepted) {
                LegalConsentScreen(
                    isDark = isDark,
                    onOpenLink = { url ->
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    },
                    onAccept = {
                        settingsManager.isLegalAccepted = true
                        legalAccepted = true
                    }
                )
            } else {
                // Разрешения запрашиваются по очереди: по одному на шаг.
                if (onboardingStep < 2) {
                OnboardingStepDialog(
                    step = onboardingStep,
                    onGrantMic = {
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                            != PackageManager.PERMISSION_GRANTED
                        ) {
                            requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            onboardingStep = 1
                        }
                    },
                    onNext = { onboardingStep += 1 },
                    onFinish = {
                        settingsManager.isOnboardingShown = true
                        onboardingStep = 2
                    },
                    onOpenAccessibility = {
                        settingsManager.isOnboardingShown = true
                        onboardingStep = 2
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                )
            }

                AiKeySettingsScreen(
                    settingsManager = settingsManager,
                    isDark = isDark,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        themeMode = mode
                        settingsManager.themeMode = mode
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiKeySettingsScreen(
    settingsManager: SettingsManager,
    isDark: Boolean,
    themeMode: String = "system",
    onThemeModeChange: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var userTier by remember { mutableStateOf(settingsManager.userTier) }

    var tierMessage by remember { mutableStateOf<String?>(null) }
    var serverTier by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val uiState = remember { SettingsUiState(settingsManager) }

    // Системная интеграция: показываем шаги, только если что-то не включено.
    var imeEnabled by remember { mutableStateOf(isKeyboardEnabled(context)) }
    var a11yEnabled by remember { mutableStateOf(isAccessibilityEnabled(context)) }
    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                imeEnabled = isKeyboardEnabled(context)
                a11yEnabled = isAccessibilityEnabled(context)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    val bg = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    // Показываем серверный тариф, если связь есть; иначе локальный.
    val displayTier = serverTier ?: userTier

    // Один раз при открытии экрана: чтобы карточка тарифа знала серверный тариф.
    // Постоянного пинга больше нет.
    LaunchedEffect(Unit) {
        ApiClient.baseUrl = settingsManager.serverUrl
        ApiClient.apiKey = settingsManager.apiKey
        ApiClient.deviceId = settingsManager.deviceId
        ApiClient.checkStatus().onSuccess { status -> serverTier = status.tier }
    }

    // Устройство владельца (первое подключившееся) видит переключатель PRO/START.
    var isOwner by remember { mutableStateOf(settingsManager.isOwnerDevice) }
    var tierBusy by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = UiStrings.settingsTitle, fontWeight = FontWeight.Bold)
                },
                actions = {
                    val isPro = displayTier == "pro"
                    Surface(
                        color = if (isPro) AiAccent.copy(alpha = 0.18f) else textColor.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = if (isPro) "PRO" else "START",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPro) AiAccent else textColor.copy(alpha = 0.7f),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bg, titleContentColor = textColor)
            )
        },
        containerColor = bg
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                // Клавиатура сжимает окно (adjustResize в манифесте) и добавляет
                // отступ под себя: поля ввода не оказываются под клавиатурой.
                .imePadding()
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Тариф и подписка: крупный блок, по умолчанию свёрнут.
            CollapsibleSection(
                id = "tariff",
                title = UiStrings.subscriptionTitle,
                summary = if (displayTier == "pro") UiStrings.subscriptionActive else UiStrings.subscriptionInactive,
                settingsManager = settingsManager,
                isDark = isDark
            ) {
            TariffCard(
                settingsManager = settingsManager,
                isDark = isDark,
                tier = displayTier,
                isOwner = isOwner,
                isBusy = tierBusy,
                onToggleTier = { newTier ->
                    if (!tierBusy) {
                        tierBusy = true
                        ApiClient.baseUrl = settingsManager.serverUrl
                        ApiClient.apiKey = settingsManager.apiKey
                        ApiClient.deviceId = settingsManager.deviceId
                        ApiClient.deviceToken = settingsManager.deviceToken
                        scope.launch {
                            ApiClient.setDevTier(newTier)
                                .onSuccess { applied ->
                                    tierBusy = false
                                    userTier = applied
                                    settingsManager.userTier = applied
                                    serverTier = applied
                                    Toast.makeText(
                                        context,
                                        UiStrings.tierChanged(applied.uppercase()),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                .onFailure { error ->
                                    tierBusy = false
                                    tierMessage = describeTierError(error)
                                }
                        }
                    }
                },
                onOpenSubscription = {
                    context.startActivity(Intent(context, SubscriptionActivity::class.java))
                }
            )
            }

            // Счётчик набранных символов: шутливая игра сразу под тарифом.
            CharacterCounterCard(settingsManager = settingsManager, isDark = isDark)

            // БЛОК 2: СИСТЕМНАЯ ИНТЕГРАЦИЯ
            // Показываем только то, что ещё не включено: включённое — не шумит.
            // Если пользователь отозвал разрешение, шаг возвращается с предупреждением.
            if (!imeEnabled || !a11yEnabled) {
                SettingsCategoryTitle(UiStrings.systemCategory)
            }
            if (!imeEnabled) {
                SettingsActionItem(
                    icon = Icons.Default.Keyboard,
                    title = UiStrings.enableKeyboard,
                    subtitle = UiStrings.enableKeyboardWarning,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    },
                    cardBg = cardBg,
                    textColor = textColor,
                    isWarning = true
                )
            }
            if (!a11yEnabled) {
                SettingsActionItem(
                    icon = Icons.Default.Accessibility,
                    title = UiStrings.accessibility,
                    subtitle = UiStrings.accessibilityWarning,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    cardBg = cardBg,
                    textColor = textColor,
                    isWarning = true
                )
            }

            // БЛОК 2.0: ПЕРЕКЛЮЧАТЕЛИ
            SettingsCategoryTitle(UiStrings.togglesCategory)
            ThemeCard(themeMode, onThemeModeChange, isDark)
            TogglesCard(uiState, settingsManager, isDark)

            // Языки ввода: крупный блок, по умолчанию свёрнут.
            CollapsibleSection(
                id = "languages",
                title = UiStrings.languagesTitle,
                summary = "${LanguageLayouts.byId(settingsManager.lastLanguage)?.title ?: UiStrings.languagesTitle} · ${uiState.enabledLanguages.size}/${LanguageLayouts.all.size}",
                settingsManager = settingsManager,
                isDark = isDark,
                onReset = {
                    settingsManager.resetLanguages()
                    uiState.enabledLanguages = settingsManager.enabledLanguages
                }
            ) {
                LanguagesCard(uiState, settingsManager, isDark)
            }

            // Подключение к серверу: свёрнуто по умолчанию.
            CollapsibleSection(
                id = "api",
                title = UiStrings.apiCategory,
                summary = if (settingsManager.apiKey.isBlank()) {
                    UiStrings.connectionNoneSummary
                } else {
                    "${UiStrings.connectionOkSummary} · ${displayTier.uppercase()}"
                },
                settingsManager = settingsManager,
                isDark = isDark
            ) {
                ApiConnectionCard(
                    settingsManager = settingsManager,
                    isDark = isDark,
                    onServerTierChanged = { serverTier = it },
                    onOwnerChanged = { isOwner = it }
                )
            }

            // Тактильный отклик: блок появляется только при включённой вибрации.
            if (uiState.hapticEnabled) {
                CollapsibleSection(
                    id = "haptics",
                    title = UiStrings.hapticsCategory,
                    summary = UiStrings.hapticsStrengthSummary(settingsManager.hapticStrength),
                    settingsManager = settingsManager,
                    isDark = isDark,
                    defaultExpanded = true
                ) {
                    HapticsCard(state = uiState, settingsManager = settingsManager, isDark = isDark)
                }
            }

            // AI и стили: крупный блок, по умолчанию свёрнут.
            CollapsibleSection(
                id = "ai",
                title = UiStrings.aiCategory,
                summary = uiState.tone,
                settingsManager = settingsManager,
                isDark = isDark,
                onReset = {
                    settingsManager.resetAiSettings()
                    uiState.tone = settingsManager.defaultTone
                    uiState.searchEngine = settingsManager.searchEngine
                }
            ) {
                // key: после сброса пересоздаём карточку, чтобы её поля взяли новые значения.
                key(uiState.tone, uiState.searchEngine) {
                    AiToneCard(settingsManager = settingsManager, isDark = isDark)
                }
            }

            // БЛОК 4.1: ШАБЛОНЫ КОМАНД (/crypto и свои)
            TemplatesCard(isDark = isDark)

            Spacer(modifier = Modifier.height(20.dp))

            tierMessage?.let { message ->
                AlertDialog(
                    onDismissRequest = { tierMessage = null },
                    title = { Text(UiStrings.tierChangeTitle) },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = { tierMessage = null }) { Text("OK") }
                    }
                )
            }

        }
    }
}

private fun describeTierError(error: Throwable): String = when {
    error is ApiException && error.code == 403 ->
        UiStrings.tierError403
    error is ApiException && error.code == 400 ->
        UiStrings.tierError400
    error is ApiException && error.code == 404 ->
        UiStrings.tierError404
    error is ApiException && error.code == 401 ->
        UiStrings.tierError401
    error is ApiException -> UiStrings.connCode(error.code)
    else -> UiStrings.tierNoNetwork
}

@Composable
fun SettingsCategoryTitle(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = AiAccent,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
fun SettingsActionItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    cardBg: Color,
    textColor: Color,
    isWarning: Boolean = false
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = AiAccent)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = textColor)
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = if (isWarning) RecordingRed else textColor.copy(alpha = 0.6f)
                )
            }
            Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = textColor.copy(alpha = 0.4f))
        }
    }
}

/**
 * Диалог первого запуска: разрешения запрашиваются ПО ОЧЕРЕДИ.
 * 0 — микрофон (системное разрешение), 1 — служба доступности (системные настройки).
 */
@Composable
private fun OnboardingStepDialog(
    step: Int,
    onGrantMic: () -> Unit,
    onNext: () -> Unit,
    onFinish: () -> Unit,
    onOpenAccessibility: () -> Unit
) {
    val total = 2
    AlertDialog(
        onDismissRequest = { /* требуем осознанный выбор */ },
        title = { Text(UiStrings.onboardingTitle(step + 1, total)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step == 0) {
                    Text(UiStrings.onboardingMicTitle, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(
                        UiStrings.onboardingMicText,
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                } else {
                    Text(UiStrings.onboardingAccTitle, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(
                        UiStrings.onboardingAccText,
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                }
            }
        },
        confirmButton = {
            if (step == 0) {
                TextButton(onClick = onGrantMic) { Text(UiStrings.allow) }
            } else {
                TextButton(onClick = onOpenAccessibility) { Text(UiStrings.openSettings) }
            }
        },
        dismissButton = {
            if (step == 0) {
                TextButton(onClick = onNext) { Text(UiStrings.skip) }
            } else {
                TextButton(onClick = onFinish) { Text(UiStrings.done) }
            }
        }
    )
}

/** Включена ли наша клавиатура в системе. */
private fun isKeyboardEnabled(context: Context): Boolean {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        ?: return false
    val className = AiKeyBoardService::class.java.name
    return imm.enabledInputMethodList.any { info ->
        IntegrationStatus.matches(info.id, context.packageName, className)
    }
}

/** Включена ли служба доступности (перехват сообщений). */
private fun isAccessibilityEnabled(context: Context): Boolean {
    val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        ?: return false
    val className = MessengerAccessibilityService::class.java.name
    return manager.getEnabledAccessibilityServiceList(
        AccessibilityServiceInfo.FEEDBACK_ALL_MASK
    ).any { info ->
        val service = info.resolveInfo?.serviceInfo ?: return@any false
        service.packageName == context.packageName && service.name == className
    }
}
