package com.aikeybot.keyboard.ui.settings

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.network.ApiException
import com.aikeybot.keyboard.ui.theme.*
import kotlinx.coroutines.delay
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
    var statusText by remember { mutableStateOf("Проверка связи…") }
    var aiMessage by remember { mutableStateOf<String?>(null) }
    var promoMessage by remember { mutableStateOf<String?>(null) }
    var promoCode by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    // Сохраняем с задержкой, чтобы не писать в SharedPreferences на каждое нажатие.
    LaunchedEffect(serverUrl) {
        delay(300)
        settingsManager.serverUrl = serverUrl
    }
    LaunchedEffect(apiKey) {
        delay(300)
        settingsManager.apiKey = apiKey
    }
    DisposableEffect(Unit) {
        onDispose {
            settingsManager.serverUrl = serverUrl
            settingsManager.apiKey = apiKey
        }
    }

    suspend fun runStatusCheck() {
        ApiClient.baseUrl = serverUrl
        ApiClient.apiKey = apiKey
        ApiClient.deviceId = settingsManager.deviceId
        ApiClient.checkStatus()
            .onSuccess { status ->
                statusOk = true
                statusText = "Сервер доступен · тариф ${status.tier.uppercase()}"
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
                    Text("Проверить", fontSize = 11.sp)
                }
            }

            val urlValid = isValidServerUrl(serverUrl)
            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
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
                onValueChange = { apiKey = it },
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
                                runStatusCheck()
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

private fun describePromoError(error: Throwable): String = when {
    error is ApiException && error.code == 404 -> "Промокод не найден."
    error is ApiException && error.code == 409 -> "Промокод уже использован."
    error is ApiException && error.code == 400 -> "Пустой промокод."
    error is ApiException -> "Сервер вернул код ${error.code}."
    else -> "Нет связи с сервером."
}
