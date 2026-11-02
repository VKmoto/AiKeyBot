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

data class OzonProductItem(
    val title: String,
    val price: String,
    val rating: String,
    val url: String,
    val image_url: String? = null
)
data class MarketplaceSearchRequest(val query: String)
data class MarketplaceSearchResponse(val query: String, val items: List<OzonProductItem>)

data class SpeechToTextResponse(val text: String)

/**
 * Полнофункциональный сетевой клиент Android-клавиатуры
 */
object ApiClient {
    // 10.0.2.2 - локальный хост в эмуляторе Android Studio, динамически переопределяется из SettingsManager
    var baseUrl: String = "http://10.0.2.2:8000/api/v1"
    var apiKey: String = ""
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val AUDIO_WAV = "audio/wav".toMediaType()
    private val gson = Gson()

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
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
     * Поиск товаров на Ozon по скопированному запросу
     */
    suspend fun searchOzon(query: String): Result<List<OzonProductItem>> = withContext(Dispatchers.IO) {
        postJson("/keyboard/marketplace-search", MarketplaceSearchRequest(query)) {
            gson.fromJson(it, MarketplaceSearchResponse::class.java).items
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
            val request = requestBuilder.build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                val parsed = gson.fromJson(body, SpeechToTextResponse::class.java)
                Result.success(parsed.text)
            } else {
                Result.failure(Exception("HTTP ${response.code}: ${response.message}"))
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
            val request = requestBuilder.build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val responseStr = response.body?.string() ?: ""
                Result.success(parser(responseStr))
            } else {
                Result.failure(Exception("Ошибка сервера: ${response.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
