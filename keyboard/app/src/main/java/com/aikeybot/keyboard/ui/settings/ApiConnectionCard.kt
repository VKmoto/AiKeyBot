package com.aikeybot.keyboard.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Карточка связи с сервером.
 *
 * Адрес сервера зашит в приложение, а персональный ключ устройству выдаётся
 * автоматически при первом запуске — пользователю нечего настраивать. Здесь только
 * состояние связи, проверка AI и ввод промокода (месяц PRO) для близких.
 */
@Composable
fun ApiConnectionCard(
    settingsManager: SettingsManager,
    isDark: Boolean,
    onServerTierChanged: (String) -> Unit,
    onOwnerChanged: (Boolean) -> Unit = {}
) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var statusOk by remember { mutableStateOf<Boolean?>(null) }
    var statusText by remember { mutableStateOf(UiStrings.checking) }
    var isCheckingConnection by remember { mutableStateOf(false) }
    var aiMessage by remember { mutableStateOf<String?>(null) }
    var isCheckingAi by remember { mutableStateOf(false) }
    var promoCode by remember { mutableStateOf("") }
    var promoMessage by remember { mutableStateOf<String?>(null) }
    var isRedeeming by remember { mutableStateOf(false) }

    fun configureApi() {
        ApiClient.baseUrl = settingsManager.serverUrl
        ApiClient.apiKey = settingsManager.apiKey
        ApiClient.deviceId = settingsManager.deviceId
        ApiClient.deviceToken = settingsManager.deviceToken
    }

    fun applyStatus(status: com.aikeybot.keyboard.network.StatusResponse) {
        statusOk = true
        statusText = UiStrings.serverPlan(status.tier.uppercase())
        onServerTierChanged(status.tier)
        onOwnerChanged(status.owner)
        settingsManager.isOwnerDevice = status.owner
        if (!status.pro_until.isNullOrBlank()) settingsManager.proUntil = status.pro_until
    }

    suspend fun registerFreshKey() {
        settingsManager.apiKey = ""
        ApiClient.registerDevice().onSuccess { registered ->
            if (registered.isNotBlank()) settingsManager.apiKey = registered
        }
    }

    suspend fun runStatusCheck(showToast: Boolean = false) {
        if (isCheckingConnection) return
        isCheckingConnection = true
        statusText = UiStrings.checking
        if (showToast) {
            Toast.makeText(context, UiStrings.checking, Toast.LENGTH_SHORT).show()
        }
        try {
            // Первый запуск или ключ отвергнут сервером — получаем персональный ключ.
            if (settingsManager.apiKey.isBlank() || ApiClient.apiKeyInvalid) {
                ApiClient.apiKeyInvalid = false
                registerFreshKey()
            }
            configureApi()

            val first = ApiClient.checkStatus()
            val status = first.getOrNull()
            if (status != null) {
                applyStatus(status)
                if (showToast) Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
                return
            }

            val error = first.exceptionOrNull()
            if (error is ApiException && error.code == 401) {
                // Ключ не принят (например, после смены схемы авторизации): берём новый.
                registerFreshKey()
                configureApi()
                ApiClient.checkStatus()
                    .onSuccess {
                        applyStatus(it)
                        if (showToast) Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
                    }
                    .onFailure { failure ->
                        statusOk = false
                        statusText = describeConnectionError(failure)
                        if (showToast) Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
                    }
                return
            }

            statusOk = false
            statusText = describeConnectionError(error ?: IllegalStateException())
            if (showToast) Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
        } finally {
            isCheckingConnection = false
        }
    }

    LaunchedEffect(Unit) { runStatusCheck() }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(UiStrings.serverLabel, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
                    Text(
                        text = settingsManager.serverUrl
                            .replace("https://", "")
                            .replace("http://", "")
                            .substringBefore("/"),
                        fontSize = 14.sp,
                        color = textColor
                    )
                }
                val dotColor = when (statusOk) {
                    true -> SuccessGreen
                    false -> RecordingRed
                    null -> textColor.copy(alpha = 0.3f)
                }
                Text("●", fontSize = 14.sp, color = dotColor)
            }

            Text(statusText, fontSize = 12.sp, color = textColor.copy(alpha = 0.7f))
            Text(
                text = "${UiStrings.deviceIdLabel}: ${settingsManager.deviceId}",
                fontSize = 9.sp,
                color = textColor.copy(alpha = 0.45f)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { scope.launch { runStatusCheck(showToast = true) } },
                    enabled = !isCheckingConnection,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(
                        if (isCheckingConnection) UiStrings.checking else UiStrings.checkConnection,
                        fontSize = 12.sp
                    )
                }
                TextButton(
                    onClick = {
                        if (isCheckingAi) return@TextButton
                        isCheckingAi = true
                        aiMessage = UiStrings.checkingAi
                        // Сразу показываем, что запрос пошёл: иначе при таймауте
                        // выглядит как «нажал и ничего не произошло».
                        Toast.makeText(context, UiStrings.checkingAi, Toast.LENGTH_SHORT).show()
                        configureApi()
                        scope.launch {
                            val result = try {
                                withTimeoutOrNull(25_000L) { ApiClient.checkAi() }
                            } catch (error: Exception) {
                                Result.failure(error)
                            }
                            // result имеет тип Result<...>? — берём значение через ?.fold,
                            // а не через when: smart cast по nullable Result не сработает.
                            val message = result?.fold(
                                onSuccess = { UiStrings.aiOk },
                                onFailure = { error -> UiStrings.aiError(error.message) },
                            ) ?: UiStrings.aiCheckTimeout
                            aiMessage = message
                            isCheckingAi = false
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !isCheckingAi,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = if (isCheckingAi) UiStrings.checkingAi else UiStrings.checkAi,
                        fontSize = 12.sp
                    )
                }
            }

            aiMessage?.let { message ->
                Text(message, fontSize = 11.sp, color = textColor.copy(alpha = 0.6f))
            }

            HorizontalDivider(color = textColor.copy(alpha = 0.1f))

            // Промокод: месяц PRO для близких — выдаёт владелец в боте.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = promoCode,
                    onValueChange = { promoCode = it.uppercase() },
                    label = { Text(UiStrings.promoLabel, fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { })
                )
                Button(
                    onClick = {
                        if (promoCode.isNotBlank() && !isRedeeming) {
                            isRedeeming = true
                            promoMessage = null
                            configureApi()
                            scope.launch {
                                ApiClient.redeemPromo(promoCode.trim(), settingsManager.deviceId)
                                    .onSuccess { redeemed ->
                                        if (redeemed.token.isNotBlank()) {
                                            settingsManager.deviceToken = redeemed.token
                                            ApiClient.deviceToken = redeemed.token
                                        }
                                        if (redeemed.recovery_code.isNotBlank()) {
                                            settingsManager.recoveryCode = redeemed.recovery_code
                                        }
                                        settingsManager.proUntil = redeemed.pro_until
                                        promoMessage = UiStrings.promoActivated(redeemed.pro_until.take(10))
                                        promoCode = ""
                                        runStatusCheck()
                                    }
                                    .onFailure { error -> promoMessage = describePromoError(error) }
                                isRedeeming = false
                            }
                        }
                    },
                    enabled = promoCode.isNotBlank() && !isRedeeming
                ) {
                    Text(UiStrings.promoActivate, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            promoMessage?.let { message ->
                Text(message, fontSize = 11.sp, color = textColor.copy(alpha = 0.7f))
            }
        }
    }
}

/** Тексты ошибок связи по коду ответа сервера. */
private fun describeConnectionError(error: Throwable): String = when {
    error is ApiException && error.code == 401 -> UiStrings.unauthorized
    error is ApiException -> UiStrings.connCode(error.code)
    else -> UiStrings.connNoNetwork
}

private fun describePromoError(error: Throwable): String = when {
    error is ApiException && error.code == 404 -> UiStrings.promoNotFound
    error is ApiException && error.code == 409 -> UiStrings.promoUsed
    error is ApiException -> UiStrings.connCode(error.code)
    else -> UiStrings.connNoNetwork
}
