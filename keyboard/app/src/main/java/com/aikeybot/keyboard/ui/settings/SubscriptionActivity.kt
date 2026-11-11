package com.aikeybot.keyboard.ui.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.network.ApiException
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Экран подписки PRO.
 *
 * PRO привязан к устройству, а не к Telegram-аккаунту: покупка не требует
 * регистрации и почты. Оплата — Робокасса (100 ₽/мес или 1000 ₽/год), после неё
 * сервер выдаёт токен устройства и код восстановления. Код переносит подписку
 * на новый телефон, если старый сломался или система переустановлена.
 */
class SubscriptionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsManager = SettingsManager(this)
        setContent {
            val isDark = settingsManager.isDarkTheme(isSystemInDarkTheme())
            ApplySystemBars(isDark)
            MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
                SubscriptionScreen(settingsManager, isDark)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubscriptionScreen(settingsManager: SettingsManager, isDark: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var proUntil by remember { mutableStateOf(settingsManager.proUntil) }
    var recoveryCode by remember { mutableStateOf(settingsManager.recoveryCode) }
    var recoverInput by remember { mutableStateOf("") }
    var ownerCode by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val bg = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText

    fun configureApi() {
        ApiClient.baseUrl = settingsManager.serverUrl
        ApiClient.apiKey = settingsManager.apiKey
        ApiClient.deviceId = settingsManager.deviceId
        ApiClient.deviceToken = settingsManager.deviceToken
    }

    fun applyStatus(tier: String, until: String?) {
        if (tier == "pro" && !until.isNullOrBlank()) {
            proUntil = until
            settingsManager.proUntil = until
        } else {
            proUntil = ""
            settingsManager.proUntil = ""
        }
    }

    /** Проверяет подписку на сервере (после оплаты или при открытии экрана). */
    fun refreshStatus() {
        configureApi()
        scope.launch {
            ApiClient.checkStatus().onSuccess { status ->
                applyStatus(status.tier, status.pro_until)
            }
        }
    }

    /** Создаёт заказ и открывает страницу оплаты Робокассы. */
    fun startPurchase(plan: String) {
        if (busy) return
        busy = true
        configureApi()
        scope.launch {
            ApiClient.subscribe(plan)
                .onSuccess { order ->
                    busy = false
                    settingsManager.pendingClaimToken = order.claim_token
                    val opened = try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(order.payment_url)))
                        true
                    } catch (_: Exception) {
                        false
                    }
                    if (!opened) {
                        Toast.makeText(context, UiStrings.browserError, Toast.LENGTH_SHORT).show()
                    }
                }
                .onFailure {
                    busy = false
                    Toast.makeText(context, UiStrings.subscriptionLinkError, Toast.LENGTH_LONG).show()
                }
        }
    }

    /** Забирает токен устройства после оплаты. */
    fun checkPayment() {
        val claim = settingsManager.pendingClaimToken
        if (claim.isBlank()) {
            Toast.makeText(context, UiStrings.subscriptionInactive, Toast.LENGTH_SHORT).show()
            return
        }
        if (busy) return
        busy = true
        configureApi()
        scope.launch {
            ApiClient.subscribeStatus(claim)
                .onSuccess { status ->
                    busy = false
                    if (status.status == "paid") {
                        if (status.token.isNotBlank()) {
                            settingsManager.deviceToken = status.token
                            ApiClient.deviceToken = status.token
                            settingsManager.pendingClaimToken = ""
                        }
                        if (status.recovery_code.isNotBlank()) {
                            recoveryCode = status.recovery_code
                            settingsManager.recoveryCode = status.recovery_code
                        }
                        applyStatus("pro", status.pro_until)
                        Toast.makeText(context, UiStrings.subscriptionPaid, Toast.LENGTH_LONG).show()
                        refreshStatus()
                    } else {
                        Toast.makeText(context, UiStrings.subscriptionPending, Toast.LENGTH_LONG).show()
                    }
                }
                .onFailure {
                    busy = false
                    Toast.makeText(context, UiStrings.subscriptionLinkError, Toast.LENGTH_LONG).show()
                }
        }
    }

    /** Переносит подписку с другого устройства по коду восстановления. */
    fun recover() {
        val code = recoverInput.trim()
        if (code.isEmpty() || busy) return
        busy = true
        configureApi()
        scope.launch {
            ApiClient.recoverSubscription(code)
                .onSuccess { result ->
                    busy = false
                    settingsManager.deviceToken = result.token
                    ApiClient.deviceToken = result.token
                    settingsManager.recoveryCode = result.recovery_code
                    recoveryCode = result.recovery_code
                    proUntil = result.pro_until
                    settingsManager.proUntil = result.pro_until
                    recoverInput = ""
                    Toast.makeText(context, UiStrings.subscriptionRecovered, Toast.LENGTH_LONG).show()
                }
                .onFailure { error ->
                    busy = false
                    val message = when {
                        error is ApiException && error.code == 404 -> UiStrings.subscriptionRecoverCodeNotFound
                        error is ApiException && error.code == 409 -> UiStrings.subscriptionRecoverUsed
                        error is ApiException && error.code == 400 -> UiStrings.subscriptionRecoverInactive
                        else -> UiStrings.subscriptionLinkError
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
        }
    }

    /** Назначает это устройство устройством владельца по коду из бота (/owner). */
    fun claimOwner() {
        val code = ownerCode.trim()
        if (code.isEmpty() || busy) return
        busy = true
        configureApi()
        scope.launch {
            ApiClient.claimOwner(code)
                .onSuccess { result ->
                    busy = false
                    if (result.owner) {
                        settingsManager.isOwnerDevice = true
                        ownerCode = ""
                        Toast.makeText(context, UiStrings.ownerClaimed, Toast.LENGTH_LONG).show()
                    }
                }
                .onFailure { error ->
                    busy = false
                    val message = when {
                        error is ApiException && error.code == 404 -> UiStrings.ownerCodeNotFound
                        error is ApiException && error.code == 409 -> UiStrings.ownerCodeUsed
                        error is ApiException && error.code == 410 -> UiStrings.ownerCodeExpired
                        else -> UiStrings.subscriptionLinkError
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
        }
    }

    LaunchedEffect(Unit) { refreshStatus() }

    Scaffold(
        containerColor = bg,
        topBar = {
            TopAppBar(
                title = { Text(UiStrings.subscriptionTitle, fontWeight = FontWeight.Bold, color = textColor) },
                navigationIcon = {
                    IconButton(onClick = { (context as? Activity)?.finish() }) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = UiStrings.back, tint = textColor)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bg)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Статус подписки
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (proUntil.isNotBlank()) UiStrings.subscriptionActive else UiStrings.subscriptionInactive,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (proUntil.isNotBlank()) SuccessGreen else textColor
                    )
                    if (proUntil.isNotBlank()) {
                        Text(
                            text = UiStrings.subscriptionUntil(proUntil.take(10)),
                            fontSize = 13.sp,
                            color = textColor.copy(alpha = 0.7f)
                        )
                    }
                    Text(UiStrings.subscriptionHint, fontSize = 11.sp, color = textColor.copy(alpha = 0.6f))
                }
            }

            // Тарифы
            Button(
                onClick = { startPurchase("month") },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(UiStrings.subscriptionMonth)
            }
            Button(
                onClick = { startPurchase("year") },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(UiStrings.subscriptionYear)
            }
            OutlinedButton(
                onClick = { checkPayment() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(UiStrings.subscriptionCheckPayment, fontSize = 13.sp)
            }

            HorizontalDivider()

            // Код восстановления: свой и перенос на новое устройство
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(UiStrings.subscriptionRecoveryTitle, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = textColor)
                    Text(
                        text = recoveryCode.ifBlank { UiStrings.subscriptionRecoveryEmpty },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (recoveryCode.isBlank()) textColor.copy(alpha = 0.4f) else AiAccent
                    )
                    Text(UiStrings.subscriptionRecoveryHint, fontSize = 11.sp, color = textColor.copy(alpha = 0.6f))

                    OutlinedTextField(
                        value = recoverInput,
                        onValueChange = { recoverInput = it.uppercase() },
                        label = { Text(UiStrings.subscriptionRecoverLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { recover() })
                    )
                    TextButton(onClick = { recover() }, enabled = recoverInput.isNotBlank() && !busy) {
                        Text(UiStrings.subscriptionRecoverButton)
                    }
                }
            }

            // Владелец: после переустановки или смены телефона можно вернуть себе переключатель.
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        UiStrings.ownerTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor
                    )
                    Text(UiStrings.ownerHint, fontSize = 11.sp, color = textColor.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = ownerCode,
                            onValueChange = { ownerCode = it.uppercase() },
                            label = { Text(UiStrings.botLinkCodeLabel, fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { claimOwner() })
                        )
                        Button(onClick = { claimOwner() }, enabled = ownerCode.isNotBlank() && !busy) {
                            Text(UiStrings.ownerClaim, fontSize = 11.sp)
                        }
                    }
                    Text(
                        text = "${UiStrings.deviceIdLabel}: ${settingsManager.deviceId}",
                        fontSize = 9.sp,
                        color = textColor.copy(alpha = 0.45f)
                    )
                }
            }

            if (busy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}
