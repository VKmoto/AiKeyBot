package com.aikeybot.keyboard

import android.content.ClipboardManager
import android.content.Context
import android.inputmethodservice.InputMethodService
import android.speech.tts.TextToSpeech
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.aikeybot.keyboard.audio.VoiceRecorder
import com.aikeybot.keyboard.data.IncomingContextRepository
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.model.*
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.network.OzonProductItem
import com.aikeybot.keyboard.ui.KeyboardMainView
import com.aikeybot.keyboard.ui.components.ModalSheetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Главный системный сервис Android AI-Клавиатуры AiKeyBot
 * Реализует LifecycleOwner, ViewModelStoreOwner и SavedStateRegistryOwner
 * для гарантированного предотвращения краша ComposeView ("ViewTreeLifecycleOwner not found")
 */
class AiKeyBoardService : InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner,
    TextToSpeech.OnInitListener {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var voiceRecorder: VoiceRecorder
    private lateinit var settingsManager: SettingsManager
    private var tts: TextToSpeech? = null

    // Состояния клавиатуры
    private val currentLayout = mutableStateOf(KeyboardLayoutType.RU)
    private val shiftState = mutableStateOf(ShiftState.OFF)
    private val clipboardSnippet = mutableStateOf<String?>(null)
    private val isLoadingAi = mutableStateOf(false)
    private val isRecordingVoice = mutableStateOf(false)
    private val activeSheet = mutableStateOf<ModalSheetType>(ModalSheetType.None)

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        voiceRecorder = VoiceRecorder(this)
        settingsManager = SettingsManager(this)
        tts = TextToSpeech(this, this)

        // Синхронизируем базовый URL сетевого клиента из настроек
        ApiClient.baseUrl = settingsManager.serverUrl
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru", "RU")
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Обновляем настройки перед показом клавиатуры
        ApiClient.baseUrl = settingsManager.serverUrl
        checkClipboard()
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decorView ->
            decorView.setViewTreeLifecycleOwner(this)
            decorView.setViewTreeViewModelStoreOwner(this)
            decorView.setViewTreeSavedStateRegistryOwner(this)
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        return ComposeView(this).apply {
            setContent {
                KeyboardMainView(
                    layoutType = currentLayout.value,
                    shiftState = shiftState.value,
                    clipboardSnippet = clipboardSnippet.value,
                    isLoadingAi = isLoadingAi.value,
                    isRecordingVoice = isRecordingVoice.value,
                    activeSheet = activeSheet.value,
                    onKeyPress = { handleKeyPress(it) },
                    onFixSpelling = { handleFixSpelling() },
                    onVoiceToggle = { handleVoiceToggle() },
                    onOpenTranslateSheet = { activeSheet.value = ModalSheetType.Translate },
                    onOpenToneSheet = { activeSheet.value = ModalSheetType.ToneOfVoice },
                    onOpenSettings = { openSettingsScreen() },
                    onOzonSearch = { query -> handleOzonSearch(query) },
                    onSmartReply = { contextText -> handleSmartReply(contextText) },
                    onCloseSheet = { activeSheet.value = ModalSheetType.None },
                    onToneSelected = { tone -> handleApplyTone(tone) },
                    onLanguageSelected = { langCode -> handleApplyTranslation(langCode) },
                    onReplySelected = { reply -> insertText(reply); activeSheet.value = ModalSheetType.None },
                    onProductSelected = { product -> handleInsertProduct(product) },
                    isHapticEnabled = settingsManager.isHapticEnabled,
                    hapticStrength = settingsManager.hapticStrength
                )
            }
        }
    }

    private fun handleKeyPress(key: KeyModel) {
        val ic: InputConnection = currentInputConnection ?: return

        when (key.action) {
            KeyAction.DELETE -> {
                ic.deleteSurroundingText(1, 0)
            }
            KeyAction.SHIFT -> {
                shiftState.value = when (shiftState.value) {
                    ShiftState.OFF -> ShiftState.ONCE
                    ShiftState.ONCE -> ShiftState.CAPS_LOCK
                    ShiftState.CAPS_LOCK -> ShiftState.OFF
                }
            }
            KeyAction.SPACE -> {
                ic.commitText(" ", 1)
            }
            KeyAction.ENTER -> {
                ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER))
            }
            KeyAction.SWITCH_LANGUAGE -> {
                currentLayout.value = when (currentLayout.value) {
                    KeyboardLayoutType.RU -> KeyboardLayoutType.EN
                    KeyboardLayoutType.EN -> KeyboardLayoutType.RU
                    KeyboardLayoutType.SYMBOLS -> KeyboardLayoutType.RU
                }
            }
            KeyAction.SWITCH_TO_SYMBOLS -> {
                currentLayout.value = KeyboardLayoutType.SYMBOLS
            }
            KeyAction.SWITCH_TO_LETTERS -> {
                currentLayout.value = KeyboardLayoutType.RU
            }
            KeyAction.NONE -> {
                val charToCommit = if (shiftState.value != ShiftState.OFF && key.primaryText.length == 1) {
                    key.primaryText.uppercase()
                } else {
                    key.primaryText
                }
                ic.commitText(charToCommit, 1)

                if (shiftState.value == ShiftState.ONCE) {
                    shiftState.value = ShiftState.OFF
                }
            }
            else -> {}
        }
    }

    /**
     * Безлимитная проверка орфографии и пунктуации (Тариф Start)
     */
    private fun handleFixSpelling() {
        val ic = currentInputConnection ?: return
        val textBefore = ic.getTextBeforeCursor(600, 0)?.toString() ?: ""
        if (textBefore.isBlank()) {
            Toast.makeText(this, "Сначала наберите текст для проверки", Toast.LENGTH_SHORT).show()
            return
        }

        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.fixSpelling(textBefore)
            isLoadingAi.value = false

            result.onSuccess { corrected ->
                ic.deleteSurroundingText(textBefore.length, 0)
                ic.commitText(corrected, 1)
                Toast.makeText(this@AiKeyBoardService, "Орфография исправлена ✨", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(this@AiKeyBoardService, "Ошибка: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Голосовой ввод (Старт/Стоп записи WAV -> Whisper API)
     */
    private fun handleVoiceToggle() {
        if (!isRecordingVoice.value) {
            val started = voiceRecorder.startRecording()
            if (started) {
                isRecordingVoice.value = true
                Toast.makeText(this, "🎙 Запись началась... Говорите", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Не удалось запустить запись аудио. Проверьте разрешение на микрофон в настройках.", Toast.LENGTH_LONG).show()
            }
        } else {
            isRecordingVoice.value = false
            isLoadingAi.value = true
            serviceScope.launch {
                val audioFile = voiceRecorder.stopRecording()
                if (audioFile != null && audioFile.exists()) {
                    val result = ApiClient.transcribeAudio(audioFile)
                    isLoadingAi.value = false
                    result.onSuccess { transcribed ->
                        insertText("$transcribed ")
                    }.onFailure { err ->
                        Toast.makeText(this@AiKeyBoardService, "Ошибка распознавания: ${err.message}", Toast.LENGTH_SHORT).show()
                    }
                    audioFile.delete()
                } else {
                    isLoadingAi.value = false
                    Toast.makeText(this@AiKeyBoardService, "Аудиозапись слишком короткая", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * Стилизация тональности (Tone of Voice)
     */
    private fun handleApplyTone(toneName: String) {
        activeSheet.value = ModalSheetType.None
        val ic = currentInputConnection ?: return
        val textBefore = ic.getTextBeforeCursor(600, 0)?.toString() ?: ""
        if (textBefore.isBlank()) {
            Toast.makeText(this, "Сначала наберите текст для стилизации", Toast.LENGTH_SHORT).show()
            return
        }

        val effectiveTone = if (settingsManager.customTonePrompt.isNotBlank() && toneName == settingsManager.defaultTone) {
            "${toneName}: ${settingsManager.customTonePrompt}"
        } else {
            toneName
        }

        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.stylize(textBefore, effectiveTone)
            isLoadingAi.value = false
            result.onSuccess { stylized ->
                ic.deleteSurroundingText(textBefore.length, 0)
                ic.commitText(stylized, 1)
                Toast.makeText(this@AiKeyBoardService, "Тон изменён: $toneName", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(this@AiKeyBoardService, "Ошибка стилизации: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Перевод текста
     */
    private fun handleApplyTranslation(targetLang: String) {
        activeSheet.value = ModalSheetType.None
        val ic = currentInputConnection ?: return
        val textBefore = ic.getTextBeforeCursor(600, 0)?.toString() ?: ""
        if (textBefore.isBlank()) {
            Toast.makeText(this, "Сначала наберите текст для перевода", Toast.LENGTH_SHORT).show()
            return
        }

        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.translate(textBefore, targetLang)
            isLoadingAi.value = false
            result.onSuccess { translated ->
                ic.deleteSurroundingText(textBefore.length, 0)
                ic.commitText(translated, 1)
                Toast.makeText(this@AiKeyBoardService, "Переведено на $targetLang", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(this@AiKeyBoardService, "Ошибка перевода: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Поиск товаров на Ozon по скопированному запросу
     */
    private fun handleOzonSearch(query: String) {
        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.searchOzon(query)
            isLoadingAi.value = false
            result.onSuccess { products ->
                if (products.isNotEmpty()) {
                    activeSheet.value = ModalSheetType.OzonProducts(products)
                } else {
                    Toast.makeText(this@AiKeyBoardService, "Товары не найдены", Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                // Fallback: быстрая поисковая ссылка
                val fallbackLink = "https://ozon.ru/search/?text=${query.take(40)}"
                insertText("Товар на Ozon: $fallbackLink")
            }
        }
    }

    /**
     * Smart Reply
     */
    private fun handleSmartReply(contextText: String) {
        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.getSmartReplies(contextText)
            isLoadingAi.value = false
            result.onSuccess { replies ->
                activeSheet.value = ModalSheetType.SmartReply(replies)
            }.onFailure {
                // Fallback быстрые ответы
                val fallbacks = listOf(
                    "Здравствуйте! Да, договорились.",
                    "Уточните, пожалуйста, подробности.",
                    "К сожалению, сейчас не смогу, давайте перенесем."
                )
                activeSheet.value = ModalSheetType.SmartReply(fallbacks)
            }
        }
    }

    private fun handleInsertProduct(product: OzonProductItem) {
        activeSheet.value = ModalSheetType.None
        val formatted = "${product.title} (${product.price}) ${product.url}"
        insertText(formatted)
        Toast.makeText(this, "Товар добавлен в чат 🛍", Toast.LENGTH_SHORT).show()
    }

    private fun openSettingsScreen() {
        val intent = android.content.Intent(this, com.aikeybot.keyboard.ui.settings.SettingsActivity::class.java).apply {
            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
    }

    private fun insertText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun checkClipboard() {
        if (!settingsManager.isClipboardTrackingEnabled) {
            clipboardSnippet.value = null
            return
        }

        // 1. Проверяем контекст из MessengerAccessibilityService (не затирая системный буфер)
        val incomingContext = IncomingContextRepository.incomingText.value
        if (!incomingContext.isNullOrBlank() && incomingContext.length > 5) {
            clipboardSnippet.value = incomingContext.trim()
            return
        }

        // 2. Fallback: системный буфер обмена
        try {
            if (clipboardManager.hasPrimaryClip()) {
                val clip = clipboardManager.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val text = clip.getItemAt(0).text?.toString()
                    if (!text.isNullOrBlank() && text.length > 5) {
                        clipboardSnippet.value = text.trim()
                        return
                    }
                }
            }
            clipboardSnippet.value = null
        } catch (_: Exception) {
            clipboardSnippet.value = null
        }
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
