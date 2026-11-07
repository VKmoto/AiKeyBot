package com.aikeybot.keyboard.network

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

// DTO модели
data class SpellCheckRequest(val text: String)
data class SpellCheckResponse(val original: String, val corrected: String)

data class TranslateRequest(val text: String, val target_language: String)
data class TranslateResponse(val original: String, val translated: String, val detected_source: String)

data class StylizeRequest(val text: String, val style: String)
data class StylizeResponse(val original: String, val stylized: String, val style_used: String)

data class SmartReplyRequest(val context_text: String)
data class SmartReplyResponse(val suggestions: List<String>)

/** Шаблон из клавиатуры: простая команда (/crypto) или промпт для нейросети. */
data class TemplateRequest(
    val command: String,
    val prompt: String = "",
    val is_prompt: Boolean = false,
    /** Аргумент встроенной команды: /ip 8.8.8.8, /country Япония. */
    val argument: String = ""
)
data class TemplateResponse(
    val command: String = "",
    val text: String = "",
    val source: String = "builtin"
)

/** Шаблон для синхронизации с ботом: команда, текст и признак «это промпт». */
data class KeyboardTemplateItem(
    val command: String,
    val text: String,
    val is_prompt: Boolean
)
data class SyncTemplatesRequest(val templates: List<KeyboardTemplateItem>)
data class SyncTemplatesResponse(
    val saved: Int = 0,
    val owner_linked: Boolean = false
)

/** Код привязки из бота: связывает это устройство с пользователем бота. */
data class LinkRequest(val code: String)
data class LinkResponse(
    val linked: Boolean = false,
    val username: String? = null
)

data class SpeechToTextResponse(val text: String)

/** Результат скачивания языкового пакета: 304 без тела или новая версия. */
data class PackDownload(
    val notModified: Boolean,
    val text: String,
    val etag: String?
)

data class StatusResponse(
    val ok: Boolean,
    val tier: String = "start",
    val ai_configured: Boolean = false,
    /** Дата окончания подписки PRO (ISO), если она активна. */
    val pro_until: String? = null,
    /** Устройство владельца: у него есть переключатель PRO/START. */
    val owner: Boolean = false
)

data class AiCheckResponse(
    val ok: Boolean,
    val tier: String = "start"
)

data class PlacesRequest(val text: String)
data class PlaceOption(
    val name: String,
    val address: String,
    val lat: Double,
    val lon: Double,
    val map_url: String
)
data class PlacesResponse(val options: List<PlaceOption> = emptyList())

data class PromoRedeemRequest(val code: String, val device_id: String)
data class PromoRedeemResponse(
    val ok: Boolean,
    val pro_until: String = "",
    val detail: String = "",
    /** Токен устройства: по нему подтверждается PRO. */
    val token: String = "",
    /** Код восстановления подписки на новое устройство. */
    val recovery_code: String = ""
)

data class SubscribeRequest(val plan: String)
data class SubscribeResponse(
    val payment_url: String = "",
    val claim_token: String = "",
    val amount: Double = 0.0,
    val days: Int = 0,
    val plan: String = ""
)
data class SubscribeStatusRequest(val claim_token: String)
data class SubscribeStatusResponse(
    val status: String = "pending",
    val token: String = "",
    val pro_until: String = "",
    val recovery_code: String = ""
)
data class RegisterResponse(val api_key: String = "", val owner: Boolean = false)
data class OwnerClaimRequest(val code: String)
data class OwnerClaimResponse(val owner: Boolean = false, val device_id: String = "")
data class DevTierRequest(val tier: String)
data class DevTierResponse(val tier: String = "")
data class RecoverRequest(val code: String)
data class RecoverResponse(
    val token: String = "",
    val pro_until: String = "",
    val recovery_code: String = ""
)

/** HTTP-ошибка сервера с кодом (401 — ключ, 403 — тариф, 502 — AI и т.п.). */
class ApiException(val code: Int, message: String) : Exception(message)

/**
 * Полнофункциональный сетевой клиент Android-клавиатуры
 */
object ApiClient {
    // Значение по умолчанию; динамически переопределяется из SettingsManager.
    var baseUrl: String = "https://aikeybot.ru/api/v1"
    var apiKey: String = ""
    var deviceId: String = ""
    //: Токен устройства: доказывает право на PRO (см. подписку в настройках).
    var deviceToken: String = ""
    //: Сервер отверг ключ (401) — при следующем показе ввода возьмём новый.
    @Volatile var apiKeyInvalid: Boolean = false
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val AUDIO_WAV = "audio/wav".toMediaType()
    private val gson = Gson()

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    /**
     * Безлимитная проверка орфографии и пунктуации (Тариф Start)
     */
    suspend fun fixSpelling(text: String): Result<String> = withContext(Dispatchers.IO) {
        postJson("/keyboard/fix-spelling", SpellCheckRequest(text)) {
            gson.fromJson(it, SpellCheckResponse::class.java).corrected
        }
    }

    /**
     * Перевод текста на выбранный язык
     */
    suspend fun translate(text: String, targetLanguage: String): Result<String> = withContext(Dispatchers.IO) {
        postJson("/keyboard/translate", TranslateRequest(text, targetLanguage)) {
            gson.fromJson(it, TranslateResponse::class.java).translated
        }
    }

    /**
     * Стилизация текста под Tone of Voice
     */
    suspend fun stylize(text: String, style: String): Result<String> = withContext(Dispatchers.IO) {
        postJson("/keyboard/stylize", StylizeRequest(text, style)) {
            gson.fromJson(it, StylizeResponse::class.java).stylized
        }
    }

    /**
     * Генерация 3 вариантов Smart Reply на скопированное сообщение
     */
    suspend fun getSmartReplies(contextText: String): Result<List<String>> = withContext(Dispatchers.IO) {
        postJson("/keyboard/smart-reply", SmartReplyRequest(contextText)) {
            gson.fromJson(it, SmartReplyResponse::class.java).suggestions
        }
    }

    /**
     * Выполняет шаблон, набранный в клавиатуре.
     *
     * Сервер нужен только там, где без него не обойтись: встроенные команды
     * (/crypto — курсы из открытых API) и шаблоны-промпты (ответ нейросети).
     * Простые шаблоны «текст на замену» подставляются локально, без сети.
     */
    suspend fun runTemplate(
        command: String,
        prompt: String,
        isPrompt: Boolean,
        argument: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        postJson("/keyboard/template", TemplateRequest(command, prompt, isPrompt, argument)) {
            gson.fromJson(it, TemplateResponse::class.java).text
        }
    }

    /**
     * Отдаёт шаблоны клавиатуры на сервер, чтобы автоответчик мог ими пользоваться.
     * Вызывается не чаще раза в час: редкая фоновая синхронизация, не на каждое нажатие.
     */
    suspend fun syncTemplates(templates: List<KeyboardTemplateItem>): Result<SyncTemplatesResponse> =
        withContext(Dispatchers.IO) {
            postJson("/keyboard/templates/sync", SyncTemplatesRequest(templates)) {
                gson.fromJson(it, SyncTemplatesResponse::class.java)
            }
        }

    /** Привязывает клавиатуру к пользователю бота по одноразовому коду. */
    suspend fun linkDevice(code: String): Result<LinkResponse> = withContext(Dispatchers.IO) {
        postJson("/keyboard/link", LinkRequest(code)) { gson.fromJson(it, LinkResponse::class.java) }
    }

    /** Лёгкая проверка связи и валидности ключа (для индикатора в настройках). */
    suspend fun checkStatus(): Result<StatusResponse> = withContext(Dispatchers.IO) {
        getJson("/keyboard/status") { gson.fromJson(it, StatusResponse::class.java) }
    }

    /** Реальная проверка доступности AI (минимальный запрос к LLM). */
    suspend fun checkAi(): Result<AiCheckResponse> = withContext(Dispatchers.IO) {
        postJson("/keyboard/ai-check", emptyMap<String, String>()) {
            gson.fromJson(it, AiCheckResponse::class.java)
        }
    }

    /** Смена тарифа владельца (работает только с MASTER_DEV_KEY). */
    /**
     * Персональный постоянный ключ устройства (выдаётся при первом запуске).
     * Приходит один раз — хранится в настройках, в базе остаётся только хэш.
     */
    suspend fun registerDevice(): Result<String> = withContext(Dispatchers.IO) {
        postJson("/keyboard/register", Unit) {
            gson.fromJson(it, RegisterResponse::class.java).api_key
        }
    }

    /** Назначает это устройство устройством владельца по коду из бота (/owner). */
    suspend fun claimOwner(code: String): Result<OwnerClaimResponse> = withContext(Dispatchers.IO) {
        postJson("/keyboard/owner/claim", OwnerClaimRequest(code)) {
            gson.fromJson(it, OwnerClaimResponse::class.java)
        }
    }

    /** Dev-Mode владельца: принудительный тариф для этого устройства (нужен мастер-ключ). */
    suspend fun setDevTier(tier: String): Result<String> = withContext(Dispatchers.IO) {
        postJson("/keyboard/dev-tier", DevTierRequest(tier)) {
            gson.fromJson(it, DevTierResponse::class.java).tier
        }
    }

    /** Поиск места по тексту сообщения (LLM + Nominatim, до 3 вариантов). */
    suspend fun findPlaces(text: String): Result<List<PlaceOption>> = withContext(Dispatchers.IO) {
        postJson("/keyboard/places", PlacesRequest(text)) {
            gson.fromJson(it, PlacesResponse::class.java).options
        }
    }

    /** Активация промокода на 30 дней Pro для этого устройства. */
    suspend fun redeemPromo(code: String, deviceId: String): Result<PromoRedeemResponse> =
        withContext(Dispatchers.IO) {
            postJson("/keyboard/promo/redeem", PromoRedeemRequest(code, deviceId)) {
                gson.fromJson(it, PromoRedeemResponse::class.java)
            }
        }

    /** Создаёт заказ подписки PRO (month | year) и возвращает ссылку на оплату. */
    suspend fun subscribe(plan: String): Result<SubscribeResponse> = withContext(Dispatchers.IO) {
        postJson("/keyboard/subscribe", SubscribeRequest(plan)) {
            gson.fromJson(it, SubscribeResponse::class.java)
        }
    }

    /** Опрос заказа: после оплаты отдаёт токен устройства и код восстановления. */
    suspend fun subscribeStatus(claimToken: String): Result<SubscribeStatusResponse> =
        withContext(Dispatchers.IO) {
            postJson("/keyboard/subscribe/status", SubscribeStatusRequest(claimToken)) {
                gson.fromJson(it, SubscribeStatusResponse::class.java)
            }
        }

    /** Переносит подписку PRO на это устройство по коду восстановления. */
    suspend fun recoverSubscription(code: String): Result<RecoverResponse> =
        withContext(Dispatchers.IO) {
            postJson("/keyboard/recover", RecoverRequest(code)) {
                gson.fromJson(it, RecoverResponse::class.java)
            }
        }

    /**
     * Высокоточный STT Whisper с удалением паразитов и авто-эмодзи
     */
    suspend fun transcribeAudio(audioFile: File): Result<String> = withContext(Dispatchers.IO) {
        try {
            val fileBody = audioFile.asRequestBody(AUDIO_WAV)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", audioFile.name, fileBody)
                .build()

            val requestBuilder = Request.Builder()
                .url("$baseUrl/keyboard/stt")
                .post(multipart)
            if (apiKey.isNotBlank()) {
                requestBuilder.addHeader("X-API-Key", apiKey)
            }
            if (deviceId.isNotBlank()) {
                requestBuilder.addHeader("X-Device-Id", deviceId)
            }
            if (deviceToken.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $deviceToken")
            }
            val request = requestBuilder.build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                val parsed = gson.fromJson(body, SpeechToTextResponse::class.java)
                Result.success(parsed.text)
            } else {
                if (response.code == 401) apiKeyInvalid = true
                Result.failure(ApiException(response.code, "HTTP ${response.code}: ${response.message}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Скачивание языкового пакета словаря (публичные данные, без PRO).
     *
     * [etag] — версия уже установленного пакета: сервер ответит 304, если она
     * актуальна. Возвращает текст «слово частота» и новый ETag.
     */
    suspend fun downloadLanguagePack(
        language: String,
        etag: String? = null
    ): Result<PackDownload> = withContext(Dispatchers.IO) {
        try {
            val builder = Request.Builder()
                .url("$baseUrl/keyboard/dictionary/$language")
                .get()
            if (!etag.isNullOrBlank()) builder.addHeader("If-None-Match", etag)
            if (apiKey.isNotBlank()) builder.addHeader("X-API-Key", apiKey)
            if (deviceId.isNotBlank()) builder.addHeader("X-Device-Id", deviceId)
            if (deviceToken.isNotBlank()) builder.addHeader("Authorization", "Bearer $deviceToken")

            client.newCall(builder.build()).execute().use { response ->
                when {
                    response.code == 304 ->
                        Result.success(PackDownload(notModified = true, text = "", etag = etag))
                    response.isSuccessful ->
                        Result.success(
                            PackDownload(
                                notModified = false,
                                text = response.body?.string().orEmpty(),
                                etag = response.header("ETag")
                            )
                        )
                    else -> {
                        if (response.code == 401) apiKeyInvalid = true
                        Result.failure(ApiException(response.code, response.body?.string().orEmpty()))
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private inline fun <T, R> postJson(endpoint: String, requestObj: T, parser: (String) -> R): Result<R> {
        return try {
            val jsonBody = gson.toJson(requestObj).toRequestBody(JSON)
            val requestBuilder = Request.Builder()
                .url("$baseUrl$endpoint")
                .post(jsonBody)
            if (apiKey.isNotBlank()) {
                requestBuilder.addHeader("X-API-Key", apiKey)
            }
            if (deviceId.isNotBlank()) {
                requestBuilder.addHeader("X-Device-Id", deviceId)
            }
            if (deviceToken.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $deviceToken")
            }
            val request = requestBuilder.build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val responseStr = response.body?.string() ?: ""
                Result.success(parser(responseStr))
            } else {
                if (response.code == 401) apiKeyInvalid = true
                Result.failure(ApiException(response.code, response.body?.string() ?: ""))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private inline fun <R> getJson(endpoint: String, parser: (String) -> R): Result<R> {
        return try {
            val requestBuilder = Request.Builder()
                .url("$baseUrl$endpoint")
                .get()
            if (apiKey.isNotBlank()) {
                requestBuilder.addHeader("X-API-Key", apiKey)
            }
            if (deviceId.isNotBlank()) {
                requestBuilder.addHeader("X-Device-Id", deviceId)
            }
            if (deviceToken.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $deviceToken")
            }
            val response = client.newCall(requestBuilder.build()).execute()
            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                Result.success(parser(body))
            } else {
                if (response.code == 401) apiKeyInvalid = true
                Result.failure(ApiException(response.code, response.body?.string() ?: ""))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
