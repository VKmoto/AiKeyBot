package com.aikeybot.keyboard.ui.settings

import com.aikeybot.keyboard.ui.UiStrings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.network.ApiException
import com.aikeybot.keyboard.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Карточка подключения к API-серверу.
 *
 * Состояние живёт внутри карточки, поэтому ввод в поля не перерисовывает весь экран
 * настроек. Связь проверяется только по запросу: при открытии карточки и по кнопке.
 */
@Composable
fun ApiConnectionCard(
    settingsManager: SettingsManager,
    isDark: Boolean,
    onServerTierChanged: (String) -> Unit
) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText

    var serverUrl by remember { mutableStateOf(settingsManager.serverUrl) }
    var apiKey by remember { mutableStateOf(settingsManager.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var urlTouched by remember { mutableStateOf(false) }
    var keyTouched by remember { mutableStateOf(false) }
    var statusOk by remember { mutableStateOf<Boolean?>(null) }
    var statusText by remember { mutableStateOf(UiStrings.checking) }
    var aiMessage by remember { mutableStateOf<String?>(null) }
    var promoMessage by remember { mutableStateOf<String?>(null) }
    var promoCode by remember { mutableStateOf("") }
    var isCheckingAi by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Ничего не пишем в настройки, пока пользователь набирает: сохраняем по завершении
    // ввода — Done, потеря фокуса, закрытие карточки — и только если значение реально
    // изменилось. Раньше здесь висели корутины с задержкой 300 мс, и SharedPreferences
    // писались почти на каждое нажатие.
    fun saveDraft() {
        if (serverUrl != settingsManager.serverUrl) settingsManager.serverUrl = serverUrl
        if (apiKey != settingsManager.apiKey) settingsManager.apiKey = apiKey
    }

    DisposableEffect(Unit) {
        onDispose { saveDraft() }
    }

    suspend fun runStatusCheck() {
        ApiClient.baseUrl = serverUrl
        ApiClient.deviceId = settingsManager.deviceId
        // Своего ключа ещё нет (первый запуск или очистка данных) — получаем.
        if (settingsManager.apiKey.isBlank()) {
            ApiClient.registerDevice().onSuccess { registered ->
                if (registered.isNotBlank()) {
                    settingsManager.apiKey = registered
                }
            }
        }
        ApiClient.apiKey = settingsManager.apiKey.ifBlank { apiKey }
        ApiClient.deviceToken = settingsManager.deviceToken
        ApiClient.checkStatus()
            .onSuccess { status ->
                statusOk = true
                statusText = UiStrings.serverPlan(status.tier.uppercase())
                onServerTierChanged(status.tier)
            }
            .onFailure { error ->
                statusOk = false
                statusText = describeConnectionError(error)
            }
    }

    // Никакого постоянного пинга: одна проверка при открытии карточки.
    LaunchedEffect(Unit) { runStatusCheck() }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    color = textColor,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { scope.launch { runStatusCheck() } }) {
                    Text(UiStrings.check, fontSize = 11.sp)
                }
            }

            val urlValid = isValidServerUrl(serverUrl)
            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text(UiStrings.urlLabel) },
                placeholder = { Text("https://aikeybot.ru/api/v1") },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged {
                        if (!it.isFocused) {
                            urlTouched = true
                            saveDraft()
                        }
                    },
                maxLines = 1,
                singleLine = true,
                isError = urlTouched && !urlValid,
                supportingText = {
                    if (urlTouched) {
                        Text(
                            text = if (urlValid) UiStrings.urlValid else UiStrings.urlInvalid,
                            color = if (urlValid) SuccessGreen else RecordingRed
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    urlTouched = true
                    saveDraft()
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
                onValueChange = { apiKey = it },
                label = { Text(UiStrings.keyLabel) },
                placeholder = { Text(UiStrings.keyPlaceholder) },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged {
                        if (!it.isFocused) {
                            keyTouched = true
                            saveDraft()
                        }
                    },
                maxLines = 1,
                singleLine = true,
                isError = keyTouched && !keyValid,
                supportingText = {
                    if (keyTouched) {
                        Text(
                            text = if (keyValid) UiStrings.keyValid else UiStrings.keyInvalid,
                            color = if (keyValid) SuccessGreen else RecordingRed
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    keyTouched = true
                    saveDraft()
                    focusManager.clearFocus()
                }),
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
                label = { Text(UiStrings.promoLabel) },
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
                            .onSuccess { redeemed ->
                                // Промокод выдаёт токен устройства — сохраняем, чтобы PRO работал.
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
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(UiStrings.promoActivate, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            Button(
                enabled = !isCheckingAi,
                onClick = {
                    isCheckingAi = true
                    ApiClient.baseUrl = serverUrl
                    ApiClient.apiKey = apiKey
                    scope.launch {
                        val message = try {
                            ApiClient.checkAi().fold(
                                onSuccess = { response ->
                                    if (response.tier == "pro" || response.tier == "business") {
                                        UiStrings.aiWorksPro(response.tier.uppercase())
                                    } else {
                                        UiStrings.aiWorksStart(response.tier.uppercase())
                                    }
                                },
                                onFailure = { error -> describeAiError(error) }
                            )
                        } catch (e: Exception) {
                            describeAiError(e)
                        }
                        isCheckingAi = false
                        aiMessage = message
                        // Тост гарантирует ответ, даже если диалог перекрыт.
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AiAccent),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (isCheckingAi) UiStrings.checkingAi else UiStrings.checkAi,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    aiMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { aiMessage = null },
            title = { Text(UiStrings.aiTitle) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { aiMessage = null }) { Text("OK") }
            }
        )
    }

    promoMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { promoMessage = null },
            title = { Text(UiStrings.promoTitle) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { promoMessage = null }) { Text("OK") }
            }
        )
    }
}

private fun isValidServerUrl(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    val uri = try {
        android.net.Uri.parse(trimmed)
    } catch (_: Exception) {
        return false
    }
    return (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
}

private fun isValidApiKey(value: String): Boolean = value.trim().length >= 8

/** Достаёт человекочитаемый detail из JSON-ответа бэкенда. */
private fun extractDetail(body: String?): String? {
    if (body.isNullOrBlank()) return null
    return try {
        org.json.JSONObject(body).optString("detail").takeIf { it.isNotBlank() }?.take(200)
    } catch (_: Exception) {
        null
    }
}

private fun describeConnectionError(error: Throwable): String = when {
    error is ApiException && error.code == 401 -> UiStrings.connInvalidKey
    error is ApiException && error.code == 403 -> UiStrings.connTierDenied
    error is ApiException -> UiStrings.connCode(error.code)
    else -> UiStrings.connNoNetwork
}

private fun describeAiError(error: Throwable): String = when {
    error is java.net.SocketTimeoutException -> UiStrings.aiTimeout
    error is ApiException && error.code == 401 -> UiStrings.aiInvalidKey
    error is ApiException && error.code == 403 -> UiStrings.aiTierDenied
    error is ApiException && error.code == 502 -> extractDetail(error.message) ?: UiStrings.aiOffline
    error is ApiException -> UiStrings.connCode(error.code)
    else -> UiStrings.aiNoNetwork
}

private fun describePromoError(error: Throwable): String = when {
    error is ApiException && error.code == 404 -> UiStrings.promoNotFound
    error is ApiException && error.code == 409 -> UiStrings.promoUsed
    error is ApiException && error.code == 400 -> UiStrings.promoEmpty
    error is ApiException -> UiStrings.connCode(error.code)
    else -> UiStrings.connNoNetwork
}
