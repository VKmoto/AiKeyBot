package com.aikeybot.keyboard.ui.settings

import com.aikeybot.keyboard.ui.UiStrings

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
    var apiExpanded by remember { mutableStateOf(false) }

    var tierMessage by remember { mutableStateOf<String?>(null) }
    var serverTier by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val uiState = remember { SettingsUiState(settingsManager) }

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

    // Счётчик тапов по логотипу для разблокировки режима разработчика (как в Android сборке)
    var logoTapCount by remember { mutableStateOf(0) }
    var isDevUnlocked by remember { mutableStateOf(settingsManager.isDevModeUnlocked) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isDevUnlocked) UiStrings.devModeTitle else UiStrings.settingsTitle,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            logoTapCount++
                            if (logoTapCount >= 5) {
                                isDevUnlocked = true
                                settingsManager.isDevModeUnlocked = true
                                android.widget.Toast.makeText(context, UiStrings.devModeUnlocked, android.widget.Toast.LENGTH_SHORT).show()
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
                // Клавиатура сжимает окно (adjustResize в манифесте) и добавляет
                // отступ под себя: поля ввода не оказываются под клавиатурой.
                .imePadding()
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
                            Text(UiStrings.tariffCurrent, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
                            Text(
                                text = if (displayTier == "pro") UiStrings.tariffPro else UiStrings.tariffStart,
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
                                    ApiClient.baseUrl = settingsManager.serverUrl
                                    ApiClient.apiKey = settingsManager.apiKey
                                    ApiClient.deviceId = settingsManager.deviceId
                                    ApiClient.deviceToken = settingsManager.deviceToken
                                    scope.launch {
                                        ApiClient.setDevTier(newTier)
                                            .onSuccess { applied ->
                                                userTier = applied
                                                settingsManager.userTier = applied
                                                serverTier = applied
                                                Toast.makeText(
                                                    context,
                                                    UiStrings.tierChanged(applied.uppercase()),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            .onFailure { error -> tierMessage = describeTierError(error) }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = if (currentTier == "pro") SuccessGreen else AiAccent),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(if (currentTier == "pro") UiStrings.enableStart else UiStrings.enablePro, fontSize = 12.sp)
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
                                    Text(UiStrings.goPro, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(UiStrings.activeUnlimited, fontSize = 12.sp, color = SuccessGreen, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = textColor.copy(alpha = 0.1f))

                    Text(
                        text = if (displayTier == "pro")
                            UiStrings.proBenefits
                        else
                            UiStrings.startBenefits,
                        fontSize = 11.sp,
                        color = textColor.copy(alpha = 0.7f)
                    )

                    // В Dev-Mode показываем id устройства: по нему включается тариф
                    // снаружи (POST /keyboard/dev-tier) и видно, какое устройство выбрано.
                    if (isDevUnlocked) {
                        Text(
                            text = "device_id: ${settingsManager.deviceId}",
                            fontSize = 9.sp,
                            color = textColor.copy(alpha = 0.45f)
                        )
                    }
                }
            }

            // Подписка PRO на устройство (без Telegram и аккаунта)
            SubscriptionCard(settingsManager = settingsManager, isDark = isDark)

            // БЛОК 2: АКТИВАЦИЯ КЛАВИАТУРЫ В СИСТЕМЕ
            SettingsCategoryTitle(UiStrings.systemCategory)
            SettingsActionItem(
                icon = Icons.Default.Keyboard,
                title = UiStrings.enableKeyboard,
                subtitle = UiStrings.enableKeyboardSub,
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                },
                cardBg = cardBg,
                textColor = textColor
            )

            SettingsActionItem(
                icon = Icons.Default.Accessibility,
                title = UiStrings.accessibility,
                subtitle = UiStrings.accessibilitySub,
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                cardBg = cardBg,
                textColor = textColor
            )

            // БЛОК 2.0: ПЕРЕКЛЮЧАТЕЛИ
            SettingsCategoryTitle(UiStrings.togglesCategory)
            TogglesCard(uiState, settingsManager, isDark)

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
                    text = UiStrings.apiCategory,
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
                ApiConnectionCard(
                    settingsManager = settingsManager,
                    isDark = isDark,
                    onServerTierChanged = { serverTier = it }
                )
            }

            // БЛОК 3: ТАКТИЛЬНЫЙ ОТКЛИК И ВИБРАЦИЯ
            SettingsCategoryTitle(UiStrings.hapticsCategory)
            HapticsCard(state = uiState, settingsManager = settingsManager, isDark = isDark)

            // БЛОК 4: AI И TONE OF VOICE
            SettingsCategoryTitle(UiStrings.aiCategory)
            AiToneCard(settingsManager = settingsManager, isDark = isDark)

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
