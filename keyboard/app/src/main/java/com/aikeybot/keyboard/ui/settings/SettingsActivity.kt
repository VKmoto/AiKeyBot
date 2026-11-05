package com.aikeybot.keyboard.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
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
            Toast.makeText(this, "Разрешение на микрофон предоставлено 🎙", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Без доступа к микрофону голосовой ввод Whisper недоступен", Toast.LENGTH_LONG).show()
        }
        // После ответа системы переходим к следующему шагу онбординга.
        if (onboardingStep == 0) onboardingStep = 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsManager = SettingsManager(this)
        onboardingStep = if (settingsManager.isOnboardingShown) 2 else 0

        setContent {
            val isDark = isSystemInDarkTheme()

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

            AiKeySettingsScreen(settingsManager = settingsManager, isDark = isDark)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiKeySettingsScreen(settingsManager: SettingsManager, isDark: Boolean) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var userTier by remember { mutableStateOf(settingsManager.userTier) }
    var hapticEnabled by remember { mutableStateOf(settingsManager.isHapticEnabled) }
    var hapticStrength by remember { mutableStateOf(settingsManager.hapticStrength.toFloat()) }
    var autoEmoji by remember { mutableStateOf(settingsManager.isAutoEmojiEnabled) }
    var defaultTone by remember { mutableStateOf(settingsManager.defaultTone) }
    var serverUrl by remember { mutableStateOf(settingsManager.serverUrl) }
    var apiKey by remember { mutableStateOf(settingsManager.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var searchEngine by remember { mutableStateOf(settingsManager.searchEngine) }
    var swipeTyping by remember { mutableStateOf(settingsManager.isSwipeTypingEnabled) }
    var apiExpanded by remember { mutableStateOf(false) }

    // Валидация полей подключения и постоянный индикатор связи.
    var urlTouched by remember { mutableStateOf(false) }
    var keyTouched by remember { mutableStateOf(false) }
    var statusOk by remember { mutableStateOf<Boolean?>(null) }
    var statusText by remember { mutableStateOf("Проверка связи…") }
    var aiMessage by remember { mutableStateOf<String?>(null) }
    var tierMessage by remember { mutableStateOf<String?>(null) }
    var promoMessage by remember { mutableStateOf<String?>(null) }
    var promoCode by remember { mutableStateOf("") }
    var serverTier by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val bg = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    // Показываем серверный тариф, если связь есть; иначе локальный.
    val displayTier = serverTier ?: userTier

    // Постоянная проверка связи с сервером (зелёный/красный огонёк).
    LaunchedEffect(Unit) {
        while (true) {
            ApiClient.baseUrl = serverUrl
            ApiClient.apiKey = apiKey
            ApiClient.checkStatus()
                .onSuccess { status ->
                    statusOk = true
                    serverTier = status.tier
                    statusText = "Сервер доступен · тариф ${status.tier.uppercase()}"
                }
                .onFailure { error ->
                    statusOk = false
                    statusText = describeConnectionError(error)
                }
            delay(10_000)
        }
    }

    // Счётчик тапов по логотипу для разблокировки режима разработчика (как в Android сборке)
    var logoTapCount by remember { mutableStateOf(0) }
    var isDevUnlocked by remember { mutableStateOf(settingsManager.isDevModeUnlocked) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isDevUnlocked) "AiKeyBot ⚙️ [DEV-MODE]" else "Настройки AiKeyBot",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            logoTapCount++
                            if (logoTapCount >= 5) {
                                isDevUnlocked = true
                                settingsManager.isDevModeUnlocked = true
                                android.widget.Toast.makeText(context, "🔓 Режим разработчика активирован!", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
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
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // БЛОК 1: ТАРИФ И ПОДПИСКА (START / PRO)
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
                        Column {
                            Text("Ваш текущий тариф:", fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
                            Text(
                                text = if (displayTier == "pro") "Тариф PRO ✨" else "Тариф START 🚀",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (displayTier == "pro") AiAccent else SuccessGreen
                            )
                        }

                        // Если разблокирован Dev-Mode — доступно прямое переключение тарифа тумблером!
                        if (isDevUnlocked) {
                            val currentTier = displayTier
                            Button(
                                onClick = {
                                    val newTier = if (currentTier == "pro") "start" else "pro"
                                    ApiClient.baseUrl = serverUrl
                                    ApiClient.apiKey = apiKey
                                    scope.launch {
                                        ApiClient.setTier(newTier)
                                            .onSuccess { applied ->
                                                userTier = applied
                                                settingsManager.userTier = applied
                                                serverTier = applied
                                                Toast.makeText(
                                                    context,
                                                    "Тариф на сервере: ${applied.uppercase()}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            .onFailure { error -> tierMessage = describeTierError(error) }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = if (currentTier == "pro") SuccessGreen else AiAccent),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(if (currentTier == "pro") "Включить START" else "Включить PRO", fontSize = 12.sp)
                            }
                        } else {
                            if (displayTier != "pro") {
                                Button(
                                    onClick = {
                                        val botUrl = "https://t.me/AiKeySecretaryBot?start=upgrade_pro"
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(botUrl)))
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AiAccent),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Перейти на PRO (390 ₽)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text("Активен безлимит", fontSize = 12.sp, color = SuccessGreen, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = textColor.copy(alpha = 0.1f))

                    Text(
                        text = if (displayTier == "pro")
                            "Вам доступны: Безлимитный Whisper STT, поиск в интернете, AI-секретарь в Telegram и все стили."
                        else
                            "Вам доступны: Безлимитная проверка орфографии и пунктуации, базовый перевод и FAQ-бот.",
                        fontSize = 11.sp,
                        color = textColor.copy(alpha = 0.7f)
                    )
                }
            }

            // БЛОК 2: АКТИВАЦИЯ КЛАВИАТУРЫ В СИСТЕМЕ
            SettingsCategoryTitle("Системная интеграция")
            SettingsActionItem(
                icon = Icons.Default.Keyboard,
                title = "Включить клавиатуру в системе",
                subtitle = "Открыть настройки методов ввода Android",
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                },
                cardBg = cardBg,
                textColor = textColor
            )

            SettingsActionItem(
                icon = Icons.Default.Accessibility,
                title = "Авточтение чатов (Accessibility)",
                subtitle = "Позволяет предлагать ответы без ручного копирования",
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                cardBg = cardBg,
                textColor = textColor
            )

            // БЛОК 2.1: ПОДКЛЮЧЕНИЕ К API-СЕРВЕРУ (гармошка — свёрнута по умолчанию)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { apiExpanded = !apiExpanded }
                    .padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Подключение к API-серверу",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AiAccent
                )
                Icon(
                    imageVector = if (apiExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = AiAccent
                )
            }
            AnimatedVisibility(visible = apiExpanded) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Постоянный индикатор связи с сервером.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when (statusOk) {
                                        true -> SuccessGreen
                                        false -> RecordingRed
                                        else -> Color.Gray
                                    }
                                )
                        )
                        Text(text = statusText, fontSize = 12.sp, color = textColor)
                    }

                    val urlValid = isValidServerUrl(serverUrl)
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            settingsManager.serverUrl = it
                        },
                        label = { Text("URL API-сервера") },
                        placeholder = { Text("https://aikeybot.ru/api/v1") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (!it.isFocused) urlTouched = true },
                        maxLines = 1,
                        singleLine = true,
                        isError = urlTouched && !urlValid,
                        supportingText = {
                            if (urlTouched) {
                                Text(
                                    text = if (urlValid) "Адрес корректен" else "Нужен полный URL, например https://aikeybot.ru/api/v1",
                                    color = if (urlValid) SuccessGreen else RecordingRed
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            urlTouched = true
                            focusManager.clearFocus()
                        }),
                        colors = if (urlTouched && urlValid) {
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SuccessGreen,
                                unfocusedBorderColor = SuccessGreen,
                                focusedContainerColor = SuccessGreen.copy(alpha = 0.08f),
                                unfocusedContainerColor = SuccessGreen.copy(alpha = 0.08f)
                            )
                        } else {
                            OutlinedTextFieldDefaults.colors()
                        }
                    )

                    val keyValid = isValidApiKey(apiKey)
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            settingsManager.apiKey = it
                        },
                        label = { Text("API-ключ (X-API-Key)") },
                        placeholder = { Text("Совпадает с SECRET_KEY / MASTER_DEV_KEY на сервере") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (!it.isFocused) keyTouched = true },
                        maxLines = 1,
                        singleLine = true,
                        isError = keyTouched && !keyValid,
                        supportingText = {
                            if (keyTouched) {
                                Text(
                                    text = if (keyValid) "Ключ заполнен" else "Ключ пустой или слишком короткий",
                                    color = if (keyValid) SuccessGreen else RecordingRed
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            keyTouched = true
                            focusManager.clearFocus()
                        }),
                        // Секрет скрыт звёздочками, но поле редактируемое.
                        visualTransformation = if (showApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            TextButton(onClick = { showApiKey = !showApiKey }) {
                                Text(if (showApiKey) "🙈" else "👁")
                            }
                        },
                        colors = if (keyTouched && keyValid) {
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SuccessGreen,
                                unfocusedBorderColor = SuccessGreen,
                                focusedContainerColor = SuccessGreen.copy(alpha = 0.08f),
                                unfocusedContainerColor = SuccessGreen.copy(alpha = 0.08f)
                            )
                        } else {
                            OutlinedTextFieldDefaults.colors()
                        }
                    )

                    OutlinedTextField(
                        value = promoCode,
                        onValueChange = { promoCode = it.uppercase() },
                        label = { Text("Промокод на PRO (30 дней)") },
                        placeholder = { Text("AIKEY-XXXXXXXX") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Button(
                        onClick = {
                            ApiClient.baseUrl = serverUrl
                            ApiClient.apiKey = apiKey
                            ApiClient.deviceId = settingsManager.deviceId
                            scope.launch {
                                ApiClient.redeemPromo(promoCode.trim(), settingsManager.deviceId)
                                    .onSuccess { proUntil ->
                                        promoMessage = "PRO активирован до ${proUntil.take(10)}"
                                        promoCode = ""
                                        ApiClient.checkStatus().onSuccess { status ->
                                            serverTier = status.tier
                                            statusText = "Сервер доступен · тариф ${status.tier.uppercase()}"
                                        }
                                    }
                                    .onFailure { error -> promoMessage = describePromoError(error) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Активировать промокод", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            ApiClient.baseUrl = serverUrl
                            ApiClient.apiKey = apiKey
                            scope.launch {
                                val result = ApiClient.checkAi()
                                aiMessage = result.fold(
                                    onSuccess = { response ->
                                        if (response.tier == "pro" || response.tier == "business") {
                                            "AI работает ✅ (тариф ${response.tier.uppercase()})"
                                        } else {
                                            "AI работает ✅, но тариф ${response.tier.uppercase()}: голос (Whisper) и стилизация недоступны — нужен PRO."
                                        }
                                    },
                                    onFailure = { error -> describeAiError(error) }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = AiAccent),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Проверить AI", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            }

            // БЛОК 3: ТАКТИЛЬНЫЙ ОТКЛИК И ВИБРАЦИЯ
            SettingsCategoryTitle("Тактильный отклик (Haptics)")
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
                            checked = hapticEnabled,
                            onCheckedChange = {
                                hapticEnabled = it
                                settingsManager.isHapticEnabled = it
                            }
                        )
                    }

                    if (hapticEnabled) {
                        Text("Сила вибрации:", fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
                        Slider(
                            value = hapticStrength,
                            onValueChange = {
                                hapticStrength = it
                                settingsManager.hapticStrength = it.toInt()
                            },
                            valueRange = 1f..3f,
                            steps = 1
                        )
                    }
                }
            }

            // БЛОК 4: AI И TONE OF VOICE
            SettingsCategoryTitle("Настройки AI и стили")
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

            Spacer(modifier = Modifier.height(20.dp))

            aiMessage?.let { message ->
                AlertDialog(
                    onDismissRequest = { aiMessage = null },
                    title = { Text("Проверка AI") },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = { aiMessage = null }) { Text("OK") }
                    }
                )
            }

            tierMessage?.let { message ->
                AlertDialog(
                    onDismissRequest = { tierMessage = null },
                    title = { Text("Смена тарифа") },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = { tierMessage = null }) { Text("OK") }
                    }
                )
            }

            promoMessage?.let { message ->
                AlertDialog(
                    onDismissRequest = { promoMessage = null },
                    title = { Text("Промокод") },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = { promoMessage = null }) { Text("OK") }
                    }
                )
            }
        }
    }
}

private fun isValidServerUrl(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    val uri = try {
        Uri.parse(trimmed)
    } catch (_: Exception) {
        return false
    }
    return (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
}

private fun isValidApiKey(value: String): Boolean = value.trim().length >= 8

private fun describeConnectionError(error: Throwable): String = when {
    error is ApiException && error.code == 401 -> "Неверный API-ключ"
    error is ApiException && error.code == 403 -> "Тариф не позволяет"
    error is ApiException -> "Сервер вернул код ${error.code}"
    else -> "Нет связи с сервером"
}

private fun describeAiError(error: Throwable): String = when {
    error is ApiException && error.code == 401 -> "Неверный API-ключ (X-API-Key). Проверьте ключ в настройках."
    error is ApiException && error.code == 403 -> "Тариф не позволяет использовать AI. Оформите PRO."
    error is ApiException && error.code == 502 -> "AI недоступна на сервере. Проверьте AI_API_KEY и AI_BASE_URL."
    error is ApiException -> "Сервер вернул код ${error.code}."
    else -> "Нет Интернета или сервер недоступен."
}

/**
 * Поле кастомного промпта с собственным состоянием: ввод не перерисовывает весь экран,
 * а запись в SharedPreferences выполняется с задержкой (не на каждое нажатие).
 */
@Composable
private fun CustomPromptField(settingsManager: SettingsManager) {
    var text by remember { mutableStateOf(settingsManager.customTonePrompt) }

    LaunchedEffect(text) {
        if (text != settingsManager.customTonePrompt) {
            delay(400)
            settingsManager.customTonePrompt = text
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Кастомный промпт для стиля (опционально)") },
        placeholder = { Text("Например: Отвечай саркастично, но с юмором") },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 2
    )
}

private fun describePromoError(error: Throwable): String = when {
    error is ApiException && error.code == 404 -> "Промокод не найден."
    error is ApiException && error.code == 409 -> "Промокод уже использован."
    error is ApiException && error.code == 400 -> "Пустой промокод."
    error is ApiException -> "Сервер вернул код ${error.code}."
    else -> "Нет связи с сервером."
}

private fun describeTierError(error: Throwable): String = when {
    error is ApiException && error.code == 403 ->
        "Смена тарифа доступна только по MASTER_DEV_KEY. Вставьте его в поле API-ключа."
    error is ApiException && error.code == 400 ->
        "На сервере не задан MASTER_TELEGRAM_ID."
    error is ApiException && error.code == 404 ->
        "Владелец не найден: отправьте /start боту."
    error is ApiException && error.code == 401 ->
        "Неверный API-ключ."
    error is ApiException -> "Сервер вернул код ${error.code}."
    else -> "Нет связи с сервером."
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
    textColor: Color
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
                Text(text = subtitle, fontSize = 11.sp, color = textColor.copy(alpha = 0.6f))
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
        title = { Text("Настройка доступа (${step + 1} из $total)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step == 0) {
                    Text("🎙 Микрофон", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(
                        "Нужен для голосовой диктовки (Whisper). Аудио записывается только пока вы держите кнопку «Голос» и отправляется на ваш сервер — нигде не сохраняется.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                } else {
                    Text("♿ Служба доступности (опционально)", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(
                        "Позволяет читать входящие сообщения в любом мессенджере и предлагать ответы без ручного копирования. Включается отдельно в системных настройках и в любой момент отключается.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                }
            }
        },
        confirmButton = {
            if (step == 0) {
                TextButton(onClick = onGrantMic) { Text("Разрешить") }
            } else {
                TextButton(onClick = onOpenAccessibility) { Text("Открыть настройки") }
            }
        },
        dismissButton = {
            if (step == 0) {
                TextButton(onClick = onNext) { Text("Пропустить") }
            } else {
                TextButton(onClick = onFinish) { Text("Готово") }
            }
        }
    )
}
