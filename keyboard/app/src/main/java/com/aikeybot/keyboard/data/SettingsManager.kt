package com.aikeybot.keyboard.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Менеджер настроек клавиатуры и параметров подписки
 */
class SettingsManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = context.getSharedPreferences("aikeybot_settings", Context.MODE_PRIVATE)

    companion object {
        /** Лимит живёт в [CustomStyles], здесь оставлен для совместимости с UI. */
        const val MAX_CUSTOM_STYLES = CustomStyles.MAX_COUNT
        private const val KEY_TIER = "user_tier" // "start" or "pro"
        private const val KEY_HAPTIC_ENABLED = "haptic_enabled"
        private const val KEY_HAPTIC_STRENGTH = "haptic_strength" // 1..3
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_DEFAULT_TONE = "default_tone"
        private const val KEY_CUSTOM_PROMPT = "custom_tone_prompt"
        private const val KEY_CUSTOM_TITLE = "custom_tone_title"
        private const val KEY_CUSTOM_STYLES = "custom_styles"
        private const val KEY_TEMPLATES = "message_templates"
        private const val KEY_TEMPLATE_SYNC_AT = "template_sync_at"
        private const val KEY_BOT_LINKED = "bot_linked"
        private const val KEY_TONE_USAGE = "tone_usage"
        private const val KEY_LANGUAGE_USAGE = "language_usage"
        private const val KEY_AUTO_EMOJI = "auto_emoji_enabled"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_ONBOARDING_SHOWN = "onboarding_shown"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_SWIPE_TYPING = "swipe_typing_enabled"
        private const val KEY_MESSAGE_CAPTURE = "message_capture_enabled"
        private const val KEY_AUTOCORRECT = "autocorrect_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_TEXT_AUTOMATION = "text_automation_enabled"
        private const val KEY_LEGAL_ACCEPTED = "legal_accepted"
        private const val KEY_SYSTEM_LANGUAGES_IMPORTED = "system_languages_imported"
        private const val KEY_ENABLED_LANGUAGES = "enabled_languages"
        private const val KEY_LAST_LANGUAGE = "last_language"
        private const val KEY_APP_LANGUAGES = "app_languages"
        private val DEFAULT_LANGUAGES = setOf("ru", "en")
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val KEY_PRO_UNTIL = "pro_until"
        private const val KEY_RECOVERY_CODE = "recovery_code"
        private const val KEY_PENDING_CLAIM = "pending_claim_token"

        // Прод-настройки по умолчанию. Можно изменить в настройках клавиатуры.
        // Ключ клиента (X-API-Key) должен совпадать с SECRET_KEY на сервере.
        private const val DEFAULT_SERVER_URL = "https://aikeybot.ru/api/v1"
        // Общего ключа в сборке нет: при первом запуске выдаётся персональный
        // ключ устройства (см. ApiClient.registerDevice и /keyboard/register).
        private const val DEFAULT_API_KEY = ""
    }

    /**
     * Стабильный идентификатор устройства (для подписки и промо).
     *
     * Для новых установок считается из ANDROID_ID: он не требует разрешений, не
     * содержит персональных данных и переживает переустановку APK с той же подписью,
     * а сбрасывается только при factory reset — это и есть «граница устройства».
     * Старое сохранённое значение не пересчитываем, чтобы не потерять уже оплаченный PRO.
     */
    val deviceId: String
        get() {
            prefs.getString(KEY_DEVICE_ID, null)?.let { return it }
            val androidId = try {
                android.provider.Settings.Secure.getString(
                    appContext.contentResolver,
                    android.provider.Settings.Secure.ANDROID_ID
                )
            } catch (_: Exception) {
                null
            }
            val generated = if (!androidId.isNullOrBlank()) {
                sha256("aikeybot-device:$androidId")
            } else {
                java.util.UUID.randomUUID().toString()
            }
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            return generated
        }

    private fun sha256(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }

    /** Токен устройства: доказывает серверу право на PRO. */
    var deviceToken: String
        get() = prefs.getString(KEY_DEVICE_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DEVICE_TOKEN, value).apply()

    /** Дата окончания подписки (ISO-строка с сервера) — для экрана подписки. */
    var proUntil: String
        get() = prefs.getString(KEY_PRO_UNTIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PRO_UNTIL, value).apply()

    /** Код восстановления подписки на новое устройство. */
    var recoveryCode: String
        get() = prefs.getString(KEY_RECOVERY_CODE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_RECOVERY_CODE, value).apply()

    /** claim-токен последнего заказа подписки: по нему забираем токен после оплаты. */
    var pendingClaimToken: String
        get() = prefs.getString(KEY_PENDING_CLAIM, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PENDING_CLAIM, value).apply()

    var userTier: String
        get() = prefs.getString(KEY_TIER, "start") ?: "start"
        set(value) = prefs.edit().putString(KEY_TIER, value).apply()

    val isPro: Boolean
        get() = userTier == "pro"

    var isHapticEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC_ENABLED, value).apply()

    /** Автозаглавная и автоматические пробелы; выключено — только вручную. */
    var isTextAutomationEnabled: Boolean
        get() = prefs.getBoolean(KEY_TEXT_AUTOMATION, true)
        set(value) = prefs.edit().putBoolean(KEY_TEXT_AUTOMATION, value).apply()

    var hapticStrength: Int
        get() = prefs.getInt(KEY_HAPTIC_STRENGTH, 2)
        set(value) = prefs.edit().putInt(KEY_HAPTIC_STRENGTH, value).apply()

    /**
     * Адрес сервера зашит в приложение: пользователю нечего настраивать,
     * а смена адреса — осознанное изменение кода.
     */
    val serverUrl: String
        get() = DEFAULT_SERVER_URL

    /** Это устройство владельца: у него есть переключатель PRO/START. */
    var isOwnerDevice: Boolean
        get() = prefs.getBoolean("owner_device", false)
        set(value) = prefs.edit().putBoolean("owner_device", value).apply()

    // Ключ авторизации API-сервера (X-API-Key). Должен совпадать с SECRET_KEY или MASTER_DEV_KEY
    // на бэкенде. В development-режиме бэкенда проверка отключена; в production — обязателен.
    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, DEFAULT_API_KEY) ?: DEFAULT_API_KEY
        set(value) = prefs.edit().putString(KEY_API_KEY, value).apply()

    var defaultTone: String
        get() = prefs.getString(KEY_DEFAULT_TONE, "Деловой") ?: "Деловой"
        set(value) = prefs.edit().putString(KEY_DEFAULT_TONE, value).apply()

    var customTonePrompt: String
        get() = prefs.getString(KEY_CUSTOM_PROMPT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_PROMPT, value).apply()

    /** Название пользовательского стиля — под ним он добавляется в список стилей. */
    var customToneTitle: String
        get() = prefs.getString(KEY_CUSTOM_TITLE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_TITLE, value).apply()

    /** Не более 10 пользовательских стилей. */
    fun customStyles(): List<CustomStyle> {
        val raw = prefs.getString(KEY_CUSTOM_STYLES, null)
        if (raw != null) {
            return try {
                val array = org.json.JSONArray(raw)
                val parsed = (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    CustomStyle(
                        title = item.optString("title", ""),
                        prompt = item.optString("prompt", "")
                    )
                }
                // Нормализация — в чистых правилах: обрезка, дедуп, лимит 10.
                CustomStyles.sanitize(parsed)
            } catch (_: Exception) {
                emptyList()
            }
        }
        // Миграция старого одиночного стиля.
        val legacyTitle = prefs.getString(KEY_CUSTOM_TITLE, "") ?: ""
        val legacyPrompt = prefs.getString(KEY_CUSTOM_PROMPT, "") ?: ""
        return CustomStyles.sanitize(listOf(CustomStyle(legacyTitle, legacyPrompt)))
    }

    fun saveCustomStyles(styles: List<CustomStyle>) {
        val array = org.json.JSONArray()
        CustomStyles.sanitize(styles).forEach { style ->
            array.put(
                org.json.JSONObject().apply {
                    put("title", style.title)
                    put("prompt", style.prompt)
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_STYLES, array.toString()).apply()
    }

    /** Свои шаблоны (без встроенных: /crypto добавляется в [Templates.all]). */
    fun templates(): List<MessageTemplate> {
        val raw = prefs.getString(KEY_TEMPLATES, null) ?: return emptyList()
        return try {
            val array = org.json.JSONArray(raw)
            val parsed = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                MessageTemplate(
                    command = item.optString("command", ""),
                    text = item.optString("text", ""),
                    isPrompt = item.optBoolean("is_prompt", false),
                    isBuiltin = false
                )
            }
            Templates.sanitize(parsed)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Привязана ли клавиатура к боту (локальный флаг для интерфейса). */
    var botLinked: Boolean
        get() = prefs.getBoolean(KEY_BOT_LINKED, false)
        set(value) = prefs.edit().putBoolean(KEY_BOT_LINKED, value).apply()

    /** Когда шаблоны последний раз уходили на сервер (мс epoch); 0 — ещё не отправляли. */
    var lastTemplateSyncAt: Long
        get() = prefs.getLong(KEY_TEMPLATE_SYNC_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_TEMPLATE_SYNC_AT, value).apply()

    fun saveTemplates(templates: List<MessageTemplate>) {
        val array = org.json.JSONArray()
        Templates.sanitize(templates).forEach { template ->
            array.put(
                org.json.JSONObject().apply {
                    put("command", template.command)
                    put("text", template.text)
                    put("is_prompt", template.isPrompt)
                }
            )
        }
        prefs.edit().putString(KEY_TEMPLATES, array.toString()).apply()
    }

    private fun loadUsage(key: String): MutableMap<String, Int> {
        val raw = prefs.getString(key, null) ?: return mutableMapOf()
        return try {
            val json = org.json.JSONObject(raw)
            val result = mutableMapOf<String, Int>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                result[name] = json.optInt(name, 0)
            }
            result
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    private fun saveUsage(key: String, usage: Map<String, Int>) {
        val json = org.json.JSONObject()
        usage.forEach { (name, count) -> json.put(name, count) }
        prefs.edit().putString(key, json.toString()).apply()
    }

    fun toneUsage(): Map<String, Int> = loadUsage(KEY_TONE_USAGE)

    fun recordToneUsage(name: String) {
        val usage = loadUsage(KEY_TONE_USAGE)
        usage[name] = (usage[name] ?: 0) + 1
        saveUsage(KEY_TONE_USAGE, usage)
    }

    fun languageUsage(): Map<String, Int> = loadUsage(KEY_LANGUAGE_USAGE)

    fun recordLanguageUsage(code: String) {
        val usage = loadUsage(KEY_LANGUAGE_USAGE)
        usage[code] = (usage[code] ?: 0) + 1
        saveUsage(KEY_LANGUAGE_USAGE, usage)
    }

    var isAutoEmojiEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_EMOJI, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_EMOJI, value).apply()

    // Показывать ли диалог первого запуска (с запросом разрешений и их объяснением)
    var isOnboardingShown: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_SHOWN, value).apply()

    // Поисковик по умолчанию для функции «Найти в интернете»: "yandex" | "google" | "duckduckgo"
    var searchEngine: String
        get() = prefs.getString(KEY_SEARCH_ENGINE, "yandex") ?: "yandex"
        set(value) = prefs.edit().putString(KEY_SEARCH_ENGINE, value).apply()

    // Свайп-набор (скольжение по клавишам)
    var isSwipeTypingEnabled: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_TYPING, true)
        set(value) = prefs.edit().putBoolean(KEY_SWIPE_TYPING, value).apply()

    /**
     * Перехват сообщений из мессенджеров (служба доступности).
     *
     * По умолчанию включён: без него клавиатура не может предлагать ответы на
     * входящие. Выключение — осознанный выбор пользователя: служба перестаёт
     * читать переписку, а уже захваченные сообщения стираются.
     */
    var isMessageCaptureEnabled: Boolean
        get() = prefs.getBoolean(KEY_MESSAGE_CAPTURE, true)
        set(value) = prefs.edit().putBoolean(KEY_MESSAGE_CAPTURE, value).apply()

    /**
     * Мягкая автозамена опечаток: исправление показывается в ленте подсказок,
     * замена — только по нажатию. Включена по умолчанию.
     */
    var isAutocorrectEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCORRECT, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOCORRECT, value).apply()

    /**
     * Включённые языки ввода (ids из [com.aikeybot.keyboard.model.LanguageLayouts]).
     *
     * Глобус листает только их. Пустой набор недопустим — вернётся русский+английский.
     */
    /** Язык, выбранный вручную в конкретном приложении (Telegram, почта...). */
    fun languageForApp(packageName: String?): String? =
        AppLanguageMemory.languageFor(prefs.getString(KEY_APP_LANGUAGES, null), packageName)

    fun rememberLanguageForApp(packageName: String?, language: String) {
        if (packageName.isNullOrBlank() || language.isBlank()) return
        val updated = AppLanguageMemory.withEntry(
            prefs.getString(KEY_APP_LANGUAGES, null),
            packageName,
            language
        )
        prefs.edit().putString(KEY_APP_LANGUAGES, updated).apply()
    }

    /**
     * Состояние гармошек настроек: свёрнутые блоки не занимают экран.
     * Хранится по id блока, поэтому переживает перезапуск приложения.
     */
    fun isSectionExpanded(id: String, default: Boolean): Boolean = SectionState.resolve(
        savedExpanded = prefs.getBoolean("section_$id", default),
        savedAt = prefs.getLong("section_${id}_at", 0L),
        now = System.currentTimeMillis(),
        default = default
    )

    /** Сброс переключателей к значениям по умолчанию. */
    fun resetToggles() {
        prefs.edit()
            .remove(KEY_HAPTIC_ENABLED)
            .remove(KEY_TEXT_AUTOMATION)
            .remove(KEY_AUTO_EMOJI)
            .remove(KEY_SWIPE_TYPING)
            .remove(KEY_MESSAGE_CAPTURE)
            .remove(KEY_AUTOCORRECT)
            .apply()
    }

    /** Сброс настроек AI: тон, поиск, свой промпт. */
    fun resetAiSettings() {
        prefs.edit()
            .remove(KEY_DEFAULT_TONE)
            .remove(KEY_SEARCH_ENGINE)
            .remove(KEY_CUSTOM_PROMPT)
            .apply()
    }

    /** Сброс языков: снова только русский и английский, активный — русский. */
    fun resetLanguages() {
        prefs.edit()
            .remove(KEY_ENABLED_LANGUAGES)
            .remove(KEY_LAST_LANGUAGE)
            .putBoolean(KEY_SYSTEM_LANGUAGES_IMPORTED, true)
            .apply()
    }

    fun setSectionExpanded(id: String, expanded: Boolean) {
        prefs.edit()
            .putBoolean("section_$id", expanded)
            .putLong("section_${id}_at", System.currentTimeMillis())
            .apply()
    }

    /** Последний выбранный язык: чтобы клавиатура не сбрасывалась на русский. */
    var lastLanguage: String
        get() = prefs.getString(KEY_LAST_LANGUAGE, "ru") ?: "ru"
        set(value) = prefs.edit().putString(KEY_LAST_LANGUAGE, value).apply()

    /**
     * Один раз при первом запуске переносит поддерживаемые языки из системных
     * настроек Android. На существующих установках с уже выбранными языками
     * ничего не меняет.
     */
    fun importSystemLanguagesOnce(
        systemLanguageCodes: List<String>,
        supported: Set<String>
    ): Boolean {
        if (prefs.getBoolean(KEY_SYSTEM_LANGUAGES_IMPORTED, false)) return false
        // Старые установки: языки уже выбирались или онбординг пройден.
        if (prefs.contains(KEY_ENABLED_LANGUAGES) || prefs.getBoolean(KEY_ONBOARDING_SHOWN, false)) {
            prefs.edit().putBoolean(KEY_SYSTEM_LANGUAGES_IMPORTED, true).apply()
            return false
        }
        enabledLanguages = SystemLanguageImport.select(
            systemLanguageCodes,
            supported,
            DEFAULT_LANGUAGES
        )
        prefs.edit().putBoolean(KEY_SYSTEM_LANGUAGES_IMPORTED, true).apply()
        return true
    }

    var enabledLanguages: Set<String>
        get() = prefs.getStringSet(KEY_ENABLED_LANGUAGES, null)?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_LANGUAGES
        set(value) {
            val safe = value.takeIf { it.isNotEmpty() } ?: DEFAULT_LANGUAGES
            prefs.edit().putStringSet(KEY_ENABLED_LANGUAGES, safe).apply()
        }

    /** Пользователь принял юридические документы на первом экране. */
    var isLegalAccepted: Boolean
        get() = prefs.getBoolean(KEY_LEGAL_ACCEPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_LEGAL_ACCEPTED, value).apply()

    /** Тема: system | light | dark. */
    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, "system") ?: "system"
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value).apply()

    /** Применяет пользовательский выбор к системной теме. */
    fun isDarkTheme(systemDark: Boolean): Boolean = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    /** Сколько символов набрано на этом устройстве (счётчик в настройках). */
    val typedChars: Long
        get() = TypedCharacterStore.read(appContext)

    fun addTypedChars(count: Int) {
        if (count > 0) TypedCharacterStore.add(appContext, count)
    }

    fun resetTypedChars() {
        TypedCharacterStore.reset(appContext)
    }

    fun flushTypedChars() {
        TypedCharacterStore.flush(appContext)
    }
}
