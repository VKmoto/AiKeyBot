package com.aikeybot.keyboard

import com.aikeybot.keyboard.ui.UiStrings

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.LocaleList
import android.os.Process
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodSubtype
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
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
import com.aikeybot.keyboard.data.CustomStyle
import com.aikeybot.keyboard.accessibility.CapturePause
import com.aikeybot.keyboard.data.AppLanguageMemory
import com.aikeybot.keyboard.data.IncomingContextRepository
import com.aikeybot.keyboard.data.LanguagePacks
import com.aikeybot.keyboard.data.MessageTemplate
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.data.Templates
import com.aikeybot.keyboard.model.*
import com.aikeybot.keyboard.swipe.capitalizeFirst
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.network.ApiException
import com.aikeybot.keyboard.network.KeyboardTemplateItem
import com.aikeybot.keyboard.network.PlaceOption
import com.aikeybot.keyboard.swipe.SwipeDictionary
import com.aikeybot.keyboard.swipe.SwipeEngineType
import com.aikeybot.keyboard.swipe.SwipeGestureController
import com.aikeybot.keyboard.swipe.SwipeKey
import com.aikeybot.keyboard.swipe.SwipeTypingProvider
import com.aikeybot.keyboard.swipe.BigramModel
import com.aikeybot.keyboard.swipe.CharNgramModel
import com.aikeybot.keyboard.swipe.SwipeWordCache
import com.aikeybot.keyboard.swipe.WordEntry
import com.aikeybot.keyboard.swipe.WordPredictor
import com.aikeybot.keyboard.ui.KeyboardMainView
import com.aikeybot.keyboard.ui.components.ModalSheetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * Главный системный сервис Android AI-Клавиатуры AiKeyBot
 * Реализует LifecycleOwner, ViewModelStoreOwner и SavedStateRegistryOwner
 * для гарантированного предотвращения краша ComposeView ("ViewTreeLifecycleOwner not found")
 */
class AiKeyBoardService : InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var clipboardManager: ClipboardManager

    // Буфер обмена меняется, пока клавиатура открыта (например, «копировать» в чате) —
    // обновляем нижнюю ленту сразу, а не только при следующем onStartInputView.
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        checkClipboard()
        if (selectedSource.value?.type == SourceType.CLIPBOARD) {
            selectedSource.value = clipboardSnippet.value?.let {
                SourceSelection(SourceType.CLIPBOARD, it)
            }
        }
    }
    private lateinit var voiceRecorder: VoiceRecorder
    private lateinit var settingsManager: SettingsManager
    // Compose-состояние темы: смена в настройках подхватывается при следующем показе клавиатуры.
    private val themeModeState = mutableStateOf("system")
    private var accessibilityHintShown = false

    // Состояния клавиатуры
    private val currentLayout = mutableStateOf(KeyboardLayoutType.RU)
    private val shiftState = mutableStateOf(ShiftState.OFF)
    // Что показывать на клавишах: учитывает автозаглавную, даже когда Shift не включён.
    private val displayShift = mutableStateOf(ShiftState.OFF)
    // Пользователь явно попросил строчную букву там, где сработала бы автозаглавная.
    private var forceLowercaseOnce = false

    private val clipboardSnippet = mutableStateOf<String?>(null)
    private val isLoadingAi = mutableStateOf(false)
    private val isRecordingVoice = mutableStateOf(false)
    private val activeSheet = mutableStateOf<ModalSheetType>(ModalSheetType.None)
    // Выбранный источник текста в нижней ленте (буфер / поле ввода / сообщение).
    private val selectedSource = mutableStateOf<SourceSelection?>(null)
    // Текст в поле ввода до курсора — для чипса «Поле ввода».
    private val inputSnippet = mutableStateOf<String?>(null)
    // Источник, выбранный для перевода/стилизации через шторку.
    private val pendingSourceText = mutableStateOf<String?>(null)

    // Свайп-набор: движок создаётся, когда известна геометрия клавиш.
    private val swipeControllerState = mutableStateOf<SwipeGestureController?>(null)
    private var swipeKeys: List<SwipeKey> = emptyList()
    private var bundledWords: List<WordEntry> = emptyList()
    private var bundledWordsLoaded = false
    private var swipeBuildInProgress = false
    private var swipeBuiltForKeys: List<SwipeKey> = emptyList()
    private var swipeBuiltForLanguage: String? = null
    private var dictionaryLoadStarted = false

    // Подсказки слов по префиксу (как в Gboard).
    private var wordPredictor: WordPredictor? = null
    private val suggestions = mutableStateOf<List<String>>(emptyList())
    private var lastSuggestionPrefix: String? = null
    // Мягкая автозамена: слово с опечаткой и его исправление для ленты подсказок.
    private data class TypoFix(val original: String, val corrected: String, val boundary: Char)
    private var pendingTypo: TypoFix? = null
    // Ввод в собственные настройки: подсказки и выбор источников не нужны.
    private var isOwnAppInput = false
    // Приложение, в котором сейчас идёт ввод: для памяти «приложение -> язык».
    private var currentInputPackage: String? = null
    // Авто-заглавная для собственных форм считается по последнему введённому символу,
    // а не чтением поля на каждое нажатие (null — состояние неизвестно, прочитаем один раз).
    private var ownAppAutoCap: Boolean? = null
    //: Язык, с которого ушли на страницу символов: возвращаемся к нему.
    private var languageBeforeSymbols: KeyboardLayoutType? = null
    private val customStylesState = mutableStateOf<List<CustomStyle>>(emptyList())
    private val toneUsageState = mutableStateOf<Map<String, Int>>(emptyMap())
    private val languageUsageState = mutableStateOf<Map<String, Int>>(emptyMap())
    private val symbolVariantsState = mutableStateOf<List<String>>(emptyList())

    private companion object {
        /** Сколько символов до курсора показываем в чипсе «Поле ввода» (превью для ленты). */
        const val INPUT_PREVIEW_LIMIT = 80

        /**
         * Сколько символов читаем из поля, когда оно выбрано источником действия.
         * Читается один раз — в момент выбора (снимок), а не на каждое движение курсора.
         */
        const val INPUT_SOURCE_LIMIT = 4000

        /** Лимит текста на стороне сервера (backend/app/api/keyboard.py): длиннее — 422. */
        const val MAX_AI_TEXT = 4000

        /** Сколько символов перед курсором смотрим при автоопределении языка. */
        private const val AUTODETECT_TEXT = 40

        /** У `/keyboard/places` лимит ниже — 1000 символов. */
        const val MAX_PLACES_TEXT = 1000

        /**
         * Фоновая синхронизация шаблонов — раз в сутки. Сразу после сохранения
         * шаблоны отправляются из экрана «Работа с шаблонами», так что суточный
         * таймер — только страховка (например, после переустановки).
         */
        const val TEMPLATE_SYNC_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        voiceRecorder = VoiceRecorder(this)
        settingsManager = SettingsManager(this)
        settingsManager.importSystemLanguagesOnce(
            systemLanguageCodes(),
            LanguageLayouts.all.map { it.id }.toSet()
        )
        themeModeState.value = settingsManager.themeMode
        // Возвращаем язык, выбранный в прошлый раз (если он всё ещё включён).
        currentLayout.value = LayoutCycle.restore(
            settingsManager.lastLanguage,
            settingsManager.enabledLanguages
        )
        customStylesState.value = settingsManager.customStyles()
        toneUsageState.value = settingsManager.toneUsage()
        languageUsageState.value = settingsManager.languageUsage()
        try {
            clipboardManager.addPrimaryClipChangedListener(clipboardListener)
        } catch (_: Exception) {
            // На некоторых прошивках слушатель недоступен — остаётся обновление по onStartInputView.
        }
        // Синхронизируем базовый URL и ключ авторизации сетевого клиента из настроек
        syncApiClient()
        // Словарь грузим не здесь, а при первом вводе в чужом приложении:
        // иначе первое открытие клавиатуры (например, в наших же настройках)
        // занимает процессор разбором 70k слов.
    }

    /** Не чаще раза в 10 секунд напоминаем принять legal-документы. */
    private var lastLegalPromptAt = 0L

    /**
     * Ленивая загрузка словаря/предиктора. В своих настройках не вызывается вовсе,
     * в остальных приложениях стартует в фоне с низким приоритетом потока.
     */
    private fun ensureDictionaryLoaded() {
        if (dictionaryLoadStarted) return
        dictionaryLoadStarted = true
        serviceScope.launch(Dispatchers.Default) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            delay(700)
            val words = SwipeWordCache.words ?: loadSwipeWords().also { SwipeWordCache.words = it }
            val charModel = SwipeWordCache.charModel
                ?: CharNgramModel.load(assets)?.also { SwipeWordCache.charModel = it }
            val bigramModel = SwipeWordCache.bigramModel
                ?: BigramModel.load(assets)?.also { SwipeWordCache.bigramModel = it }
            val lemmas = SwipeWordCache.lemmas ?: loadLemmaWords().also { SwipeWordCache.lemmas = it }
            val predictor = SwipeWordCache.predictor
                ?: WordPredictor(words, charModel, bigramModel, lemmas).also { SwipeWordCache.predictor = it }
            withContext(Dispatchers.Main) {
                bundledWords = words
                bundledWordsLoaded = true
                wordPredictor = predictor
                buildSwipeEngine()
                updateSuggestions()
            }
        }
    }

    /** Языки из системных настроек Android в порядке приоритета. */
    private fun systemLanguageCodes(): List<String> {
        val locales = LocaleList.getDefault()
        return (0 until locales.size()).map { locales.get(it).language }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Новое устройство может включить клавиатуру, ни разу не открыв приложение.
        // В этом случае обязательно показываем legal-экран, иначе согласие не собрано.
        if (!settingsManager.isLegalAccepted) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastLegalPromptAt > 10_000L) {
                lastLegalPromptAt = now
                openSettingsScreen()
            }
        }
        // Обновляем настройки перед показом клавиатуры
        themeModeState.value = settingsManager.themeMode
        ensureApiKey()
        syncApiClient()
        // Перехват выключен — старые сообщения не должны всплывать в ленте.
        if (!settingsManager.isMessageCaptureEnabled) IncomingContextRepository.clear()
        isOwnAppInput = info?.packageName == packageName
        currentInputPackage = info?.packageName
        // Новое поле ввода: язык запоминаем заново, когда уйдём на символы.
        languageBeforeSymbols = null
        // Язык могли выключить в настройках — тогда переходим на первый включённый.
        val enabled = settingsManager.enabledLanguages
        if (currentLayout.value.languageId !in enabled) {
            currentLayout.value = LayoutCycle.languages(enabled).first()
        }
        // В чужих полях подсказываем язык по hintLocales и тексту перед курсором.
        if (!isOwnAppInput) autoDetectLanguage(info)
        if (isOwnAppInput) {
            // Ввод в наших же формах (стили, URL, API-ключ, промокод).
            // Здесь клавиатуре нечего делать: ни подсказок, ни свайпа, ни буфера,
            // ни разбора JSON-настроек — всё это только нагружает главный поток,
            // пока пользователь печатает.
            suggestions.value = emptyList()
            selectedSource.value = null
            inputSnippet.value = null
            clipboardSnippet.value = null
            lastSuggestionPrefix = null
            swipeControllerState.value = null
            swipeBuiltForKeys = emptyList()
            // Состояние авто-заглавной неизвестно — прочитаем поле один раз, при первом нажатии.
            ownAppAutoCap = null
        } else {
            // Стили, частоты и языки нужны только для шторки в чужих приложениях.
            customStylesState.value = settingsManager.customStyles()
            toneUsageState.value = settingsManager.toneUsage()
            languageUsageState.value = settingsManager.languageUsage()
            ensureDictionaryLoaded()
            if (settingsManager.isSwipeTypingEnabled) {
                buildSwipeEngine()
            }
            checkClipboard()
            updateInputSnippet()
            // Раз в час отдаём шаблоны автоответчику (фоном, без влияния на ввод).
            maybeSyncTemplates()
            // Подсказку про Accessibility показываем в чужих приложениях, а не в наших
            // формах: иначе Toast вылезает прямо во время набора.
            hintIfAccessibilityDisabled()
        }
        updateShiftVisual()
    }

    /** Один раз за сессию подсказываем, если служба доступности выключена. */
    private fun hintIfAccessibilityDisabled() {
        if (accessibilityHintShown) return
        val enabled = android.provider.Settings.Secure.getString(
            contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return
        val serviceId = "$packageName/${com.aikeybot.keyboard.accessibility.MessengerAccessibilityService::class.java.name}"
        val isOn = enabled.split(':').any { it.equals(serviceId, ignoreCase = true) }
        if (!isOn) {
            accessibilityHintShown = true
            Toast.makeText(
                this,
                UiStrings.accessibilityDisabled,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (isOwnAppInput) {
            // В наших формах читаем из поля только для подсветки регистра:
            // лента источников и подсказки здесь не нужны.
            updateShiftVisual()
            return
        }
        updateInputSnippet()
        updateShiftVisual()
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
                val isDark = when (themeModeState.value) {
                    "dark" -> true
                    "light" -> false
                    else -> isSystemInDarkTheme()
                }
                // Захваченные входящие сообщения (из Accessibility-сервиса) для выбора ответа.
                val incomingTexts = IncomingContextRepository.messages
                    .collectAsState().value
                    .filter { it.isIncoming }
                    .map { it.text }
                    .takeLast(3)

                // Если выбранное сообщение исчезло после нового захвата — снимаем выбор,
                // чтобы верхняя лента не оставалась с несуществующим источником.
                LaunchedEffect(incomingTexts) {
                    val selected = selectedSource.value
                    if (selected?.type == SourceType.CAPTURE && selected.text !in incomingTexts) {
                        selectedSource.value = null
                    }
                }

                KeyboardMainView(
                    layoutType = currentLayout.value,
                    shiftState = displayShift.value,
                    clipboardSnippet = clipboardSnippet.value,
                    inputSnippet = inputSnippet.value,
                    suggestions = suggestions.value,
                    onSuggestionClick = { word -> applySuggestion(word) },
                    incomingMessages = incomingTexts,
                    selectedSource = selectedSource.value,
                    isLoadingAi = isLoadingAi.value,
                    isRecordingVoice = isRecordingVoice.value,
                    activeSheet = activeSheet.value,
                    onKeyPress = { handleKeyPress(it) },
                    onKeyLongPress = { key -> handleKeyLongPress(key) },
                    onFixSpelling = { handleFixSpelling() },
                    onVoiceToggle = { handleVoiceToggle() },
                    onOpenTranslateSheet = { handleTranslateClick() },
                    onOpenToneSheet = { handleOpenToneSheet() },
                    onWebSearch = { selectedSource.value?.text?.let { handleWebSearch(it) } },
                    onPlacesClick = { handlePlacesClick() },
                    onSmartReply = { handleSmartReplySelected() },
                    onSelectSource = { source -> toggleSource(source) },
                    onEmojiSelected = { emoji -> insertText(emoji) },
                    onTemplateClick = { handleTemplate() },
                    swipeController = swipeControllerState.value,
                    onSwipeGeometry = { keys -> onSwipeGeometry(keys) },
                    onSwipeDecoded = { candidates -> insertTopSwipeCandidate(candidates) },
                    onCloseSheet = { activeSheet.value = ModalSheetType.None },
                    onToneSelected = { tone -> handleApplyTone(tone) },
                    onLanguageSelected = { langCode -> handleApplyTranslation(langCode) },
                    onReplySelected = { reply -> replaceAllInput(reply); activeSheet.value = ModalSheetType.None },
                    onPlaceSelected = { place -> handlePlaceSelected(place) },
                    isHapticEnabled = settingsManager.isHapticEnabled,
                    hapticStrength = settingsManager.hapticStrength,
                    onCursorMove = { direction -> moveCursor(direction) },
                    isDark = isDark,
                    customStyles = customStylesState.value,
                    toneUsage = toneUsageState.value,
                    languageUsage = languageUsageState.value,
                    symbolVariants = symbolVariantsState.value,
                    onSymbolVariant = { variant ->
                        val text = if (shiftState.value != ShiftState.OFF) {
                            LanguageTypography.uppercaseFor(variant, currentLayout.value.languageId)
                        } else {
                            variant
                        }
                        insertText(text)
                        if (shiftState.value == ShiftState.ONCE) shiftState.value = ShiftState.OFF
                        symbolVariantsState.value = emptyList()
                    }
                )
            }
        }
    }

    private fun handleKeyPress(key: KeyModel) {
        if (symbolVariantsState.value.isNotEmpty()) symbolVariantsState.value = emptyList()
        // Набор текста: служба доступности не должна обходить окна мессенджеров.
        CapturePause.notifyTyping()

        val ic: InputConnection = currentInputConnection ?: return

        when (key.action) {
            KeyAction.DELETE -> {
                // Если текст выделен — удаляем весь выделенный блок целиком,
                // иначе стираем один символ перед курсором.
                val selected = ic.getSelectedText(0)
                if (!selected.isNullOrEmpty()) {
                    ic.commitText("", 1)
                } else {
                    ic.deleteSurroundingText(1, 0)
                }
                // Что осталось перед курсором — неизвестно: прочитаем один раз при следующем нажатии.
                ownAppAutoCap = null
            }
            KeyAction.SHIFT -> {
                // Если следующая буква была бы автозаглавной — тап по Shift делает её строчной.
                if (shiftState.value == ShiftState.OFF && !forceLowercaseOnce && autoCapNow(ic)) {
                    forceLowercaseOnce = true
                } else if (forceLowercaseOnce) {
                    forceLowercaseOnce = false
                    shiftState.value = ShiftState.ONCE
                } else {
                    shiftState.value = when (shiftState.value) {
                        ShiftState.OFF -> ShiftState.ONCE
                        // Caps Lock включается долгим нажатием, а обычный тап его снимает.
                        ShiftState.ONCE, ShiftState.CAPS_LOCK -> ShiftState.OFF
                    }
                }
            }
            KeyAction.SPACE -> {
                forceLowercaseOnce = false
                commitTypedText(" ")
            }
            KeyAction.ENTER -> {
                ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER))
                settingsManager.addTypedChars(1)
                // Новая строка — следующая буква снова заглавная.
                ownAppAutoCap = true
            }
            KeyAction.SWITCH_LANGUAGE -> {
                // Наш глобус 🌐 листает только языки, включённые в настройках.
                currentLayout.value = LayoutCycle.next(
                    currentLayout.value,
                    settingsManager.enabledLanguages
                )
                rememberCurrentLanguage()
                refreshSuggestionsAfterLanguageChange()
            }
            KeyAction.SWITCH_TO_SYMBOLS -> {
                // Запоминаем язык, чтобы вернуться именно к нему, а не к первому включённому.
                if (currentLayout.value.languageId != null) {
                    languageBeforeSymbols = currentLayout.value
                }
                currentLayout.value = KeyboardLayoutType.SYMBOLS
            }
            KeyAction.SWITCH_TO_MORE_SYMBOLS -> {
                if (currentLayout.value.languageId != null) {
                    languageBeforeSymbols = currentLayout.value
                }
                currentLayout.value = KeyboardLayoutType.SYMBOLS_2
            }
            KeyAction.SWITCH_TO_LETTERS -> {
                currentLayout.value = LayoutCycle.afterSymbols(
                    languageBeforeSymbols,
                    settingsManager.enabledLanguages,
                )
                languageBeforeSymbols = null
                rememberCurrentLanguage()
                refreshSuggestionsAfterLanguageChange()
            }
            KeyAction.NONE -> {
                var charToCommit = key.primaryText

                // Закрывающая пунктуация — вплотную к предыдущему слову.
                if (settingsManager.isTextAutomationEnabled &&
                    charToCommit.length == 1 && charToCommit[0] in KeyboardTextRules.attachedPunctuation
                ) {
                    var removed = 0
                    while (removed < 3 && ic.getTextBeforeCursor(1, 0)?.toString() == " ") {
                        ic.deleteSurroundingText(1, 0)
                        removed++
                    }
                }

                val isLetter = charToCommit.length == 1 && charToCommit[0].isLetter()
                val autoCapitalize = isLetter &&
                    shiftState.value == ShiftState.OFF &&
                    !forceLowercaseOnce &&
                    autoCapNow(ic)

                val languageId = currentLayout.value.languageId
                charToCommit = when {
                    forceLowercaseOnce && isLetter -> charToCommit.lowercase()
                    shiftState.value != ShiftState.OFF && isLetter ->
                        LanguageTypography.uppercaseFor(charToCommit, languageId)
                    autoCapitalize -> LanguageTypography.uppercaseFor(charToCommit, languageId)
                    else -> charToCommit
                }
                forceLowercaseOnce = false
                commitTypedText(charToCommit)

                // В своих формах состояние авто-заглавной обновляем сами: без чтения поля.
                if (isOwnAppInput) ownAppAutoCap = autoCapAfter(charToCommit)

                if (shiftState.value == ShiftState.ONCE) {
                    shiftState.value = ShiftState.OFF
                }
            }
            else -> {}
        }
        updateShiftVisual()
    }

    /**
     * Показываем заглавные клавиши, если следующая буква будет заглавной
     * из-за автозаглавной, а не только из-за Shift.
     *
     * В собственных формах состояние берём из [ownAppAutoCap]: чтение поля ввода
     * (`getTextBeforeCursor`) на каждое нажатие — это лишняя работа на каждый символ,
     * и её стоимость растёт вместе с длиной текста.
     */
    private fun updateShiftVisual() {
        val autoCap = if (!settingsManager.isTextAutomationEnabled) {
            false
        } else if (isOwnAppInput) {
            ownAppAutoCap ?: run {
                val ic = currentInputConnection ?: return
                isAutoCapContext(ic).also { ownAppAutoCap = it }
            }
        } else {
            val ic = currentInputConnection ?: return
            isAutoCapContext(ic)
        }
        displayShift.value = when {
            forceLowercaseOnce -> ShiftState.OFF
            shiftState.value != ShiftState.OFF -> shiftState.value
            autoCap -> ShiftState.ONCE
            else -> ShiftState.OFF
        }
    }

    /** Нужна ли заглавная «сейчас»: в своих формах — из локального состояния. */
    private fun autoCapNow(ic: InputConnection): Boolean {
        if (!settingsManager.isTextAutomationEnabled) return false
        if (!isOwnAppInput) return isAutoCapContext(ic)
        return ownAppAutoCap ?: isAutoCapContext(ic).also { ownAppAutoCap = it }
    }

    /**
     * Состояние авто-заглавной после ввода символа (только для наших форм):
     * «.», «!», «?» включают её, буква или цифра выключают, пробел не меняет.
     */
    private fun autoCapAfter(committed: CharSequence): Boolean? {
        if (!settingsManager.isTextAutomationEnabled) return false
        val last = committed.lastOrNull() ?: return ownAppAutoCap
        return when {
            last in ".!?" -> true
            last.isLetterOrDigit() -> false
            else -> ownAppAutoCap
        }
    }

    /**
     * Долгое нажатие: если у клавиши задан secondaryText — вставляем его.
     * Например, долгое нажатие на «.» даёт «,».
     */
    /**
     * Долгое нажатие на пробел открывает выбор эмодзи — отдельной кнопки в ленте нет.
     * Сама клавиша пробела показывает смайлик, чтобы это было очевидно.
     */
    private fun handleKeyLongPress(key: KeyModel) {
        if (key.action == KeyAction.SPACE) {
            activeSheet.value = ModalSheetType.Emoji
            return
        }
        // Долгое нажатие на «глобус» открывает настройки: отдельной клавиши внизу нет.
        if (key.action == KeyAction.SWITCH_LANGUAGE) {
            openSettingsScreen()
            return
        }
        // Долгое нажатие на Shift включает Caps Lock: весь ввод заглавными,
        // пока пользователь не нажмёт Shift обычным тапом.
        if (key.action == KeyAction.SHIFT) {
            forceLowercaseOnce = false
            shiftState.value = ShiftState.CAPS_LOCK
            updateShiftVisual()
            return
        }
        val secondary = key.secondaryText
        if (!secondary.isNullOrEmpty()) {
            // С включённым Shift второе значение тоже заглавное: «ъ» -> «Ъ», «ñ» -> «Ñ».
            val text = if (shiftState.value != ShiftState.OFF) {
                LanguageTypography.uppercaseFor(secondary, currentLayout.value.languageId)
            } else {
                secondary
            }
            commitTypedText(text)
            if (shiftState.value == ShiftState.ONCE) shiftState.value = ShiftState.OFF
            return
        }
        // Долгое нажатие на «е» даёт «ё».
        if (key.primaryText.equals("е", ignoreCase = true)) {
            val ic = currentInputConnection ?: return
            val letter = if (shiftState.value != ShiftState.OFF) "Ё" else "ё"
            commitTypedText(letter)
            if (shiftState.value == ShiftState.ONCE) shiftState.value = ShiftState.OFF
            return
        }
        // Кавычки, тире и испанские ¿/¡ зависят от языка.
        val typographic = LanguageTypography.variantsFor(
            key.primaryText,
            currentLayout.value.languageId
        )
        if (typographic.isNotEmpty()) {
            symbolVariantsState.value = typographic
            return
        }

        // Долгое нажатие на спецсимвол — редкие варианты. У языковых клавиш
        // варианты (акценты) приходят из данных раскладки.
        val variants = key.longPress.ifEmpty {
            KeyboardTextRules.symbolVariants[key.primaryText].orEmpty()
        }
        if (variants.isNotEmpty()) {
            symbolVariantsState.value = variants
        }
    }

    /**
     * Безлимитная проверка орфографии и пунктуации (Тариф Start)
     */
    private fun handleFixSpelling() {
        val source = selectedSource.value?.text
        if (source.isNullOrBlank()) {
            Toast.makeText(this, UiStrings.selectSource, Toast.LENGTH_SHORT).show()
            return
        }
        val text = fitSource(source)

        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.fixSpelling(text)
            isLoadingAi.value = false

            result.onSuccess { corrected ->
                replaceAllInput(corrected)
                Toast.makeText(this@AiKeyBoardService, UiStrings.fixDone, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(this@AiKeyBoardService, UiStrings.error(describeAiFailure(err)), Toast.LENGTH_SHORT).show()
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
                Toast.makeText(this, UiStrings.recordingStarted, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, UiStrings.recordingFailed, Toast.LENGTH_LONG).show()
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
                        replaceAllInput(transcribed)
                    }.onFailure { err ->
                        Toast.makeText(this@AiKeyBoardService, UiStrings.recognitionError(err.message), Toast.LENGTH_SHORT).show()
                    }
                    audioFile.delete()
                } else {
                    isLoadingAi.value = false
                    Toast.makeText(this@AiKeyBoardService, UiStrings.recordingTooShort, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * Стилизация тональности (Tone of Voice)
     */
    private fun handleApplyTone(toneName: String) {
        activeSheet.value = ModalSheetType.None
        val source = pendingSourceText.value
        pendingSourceText.value = null
        if (source.isNullOrBlank()) {
            Toast.makeText(this, UiStrings.selectSource, Toast.LENGTH_SHORT).show()
            return
        }
        val text = fitSource(source)

        // Пользовательский стиль — отдельная запись в списке; его промпт уходит в LLM.
        val custom = settingsManager.customStyles().firstOrNull { it.title == toneName }
        val effectiveTone = if (custom != null && custom.prompt.isNotBlank()) {
            "${custom.title}: ${custom.prompt}"
        } else {
            toneName
        }
        settingsManager.recordToneUsage(toneName)
        toneUsageState.value = settingsManager.toneUsage()

        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.stylize(text, effectiveTone)
            isLoadingAi.value = false
            result.onSuccess { stylized ->
                replaceAllInput(stylized)
                Toast.makeText(this@AiKeyBoardService, UiStrings.toneChanged(toneName), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(this@AiKeyBoardService, UiStrings.styleError(describeAiFailure(err)), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Перевод текста. Если выбрано захваченное сообщение — переводим его
     * и вставляем перевод в поле ввода; иначе переводим текст перед курсором.
     */
    private fun handleApplyTranslation(targetLang: String) {
        activeSheet.value = ModalSheetType.None
        val source = pendingSourceText.value
        pendingSourceText.value = null
        if (source.isNullOrBlank()) {
            Toast.makeText(this, UiStrings.selectSource, Toast.LENGTH_SHORT).show()
            return
        }
        val text = fitSource(source)

        settingsManager.recordLanguageUsage(targetLang)
        languageUsageState.value = settingsManager.languageUsage()

        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.translate(text, targetLang)
            isLoadingAi.value = false
            result.onSuccess { translated ->
                replaceAllInput(translated)
                Toast.makeText(this@AiKeyBoardService, UiStrings.translatedTo(targetLang), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(this@AiKeyBoardService, UiStrings.translateError(describeAiFailure(err)), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Поиск в интернете по скопированному запросу: открываем браузер по умолчанию.
     * Маркетплейсы не дают открытого API поиска по каталогу, поэтому просто
     * передаём запрос в поисковую систему (гугл/яндекс/DDG).
     */
    private fun handleWebSearch(query: String) {
        val url = buildSearchUrl(query)
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, UiStrings.browserError, Toast.LENGTH_SHORT).show()
        }
    }

    /** Ищет место по выбранному источнику и показывает до 3 вариантов. */
    private fun handlePlacesClick() {
        val source = selectedSource.value?.text
        if (source.isNullOrBlank()) {
            Toast.makeText(this, UiStrings.selectSource, Toast.LENGTH_SHORT).show()
            return
        }
        val text = fitSource(source, MAX_PLACES_TEXT)
        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.findPlaces(text)
            isLoadingAi.value = false
            result.onSuccess { places ->
                if (places.isEmpty()) {
                    Toast.makeText(this@AiKeyBoardService, UiStrings.placeNotFound, Toast.LENGTH_SHORT).show()
                } else {
                    activeSheet.value = ModalSheetType.Places(places)
                }
            }.onFailure { error ->
                Toast.makeText(
                    this@AiKeyBoardService,
                    UiStrings.searchError(describeAiFailure(error)),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /** Вставляет выбранное место в поле ввода: название, адрес и ссылку на карту. */
    private fun handlePlaceSelected(place: PlaceOption) {
        activeSheet.value = ModalSheetType.None
        val text = buildString {
            append("📍 ").append(place.name).append('\n')
            if (place.address.isNotBlank()) append(place.address).append('\n')
            append(place.map_url)
        }
        replaceAllInput(text)
    }

    private fun buildSearchUrl(query: String): String {
        val encoded = try {
            URLEncoder.encode(query, "UTF-8")
        } catch (_: Exception) {
            query
        }
        return when (settingsManager.searchEngine) {
            "google" -> "https://www.google.com/search?q=$encoded"
            "duckduckgo" -> "https://duckduckgo.com/?q=$encoded"
            else -> "https://yandex.ru/search/?text=$encoded"
        }
    }

    /** Smart Reply по выбранному источнику (буфер/поле ввода/сообщение). */
    private fun handleSmartReplySelected() {
        val text = selectedSource.value?.text
        if (text.isNullOrBlank()) {
            Toast.makeText(this, UiStrings.selectSource, Toast.LENGTH_SHORT).show()
            return
        }
        handleSmartReply(text)
    }

    /** Перевод: запоминаем выбранный источник и открываем выбор языка. */
    private fun handleTranslateClick() {
        pendingSourceText.value = selectedSource.value?.text
        activeSheet.value = ModalSheetType.Translate
    }

    /** Стилизация: запоминаем выбранный источник и открываем выбор тона. */
    private fun handleOpenToneSheet() {
        pendingSourceText.value = selectedSource.value?.text
        activeSheet.value = ModalSheetType.ToneOfVoice
    }

    /**
     * Smart Reply: варианты генерирует LLM по выбранному сообщению.
     * При ошибке честно сообщаем, а не подставляем стандартные ответы.
     */
    private fun handleSmartReply(contextText: String) {
        val text = fitSource(contextText)
        isLoadingAi.value = true
        serviceScope.launch {
            val result = ApiClient.getSmartReplies(text)
            isLoadingAi.value = false
            result.onSuccess { replies ->
                if (replies.isEmpty()) {
                    Toast.makeText(this@AiKeyBoardService, UiStrings.aiNoVariants, Toast.LENGTH_SHORT).show()
                } else {
                    activeSheet.value = ModalSheetType.SmartReply(replies)
                }
            }.onFailure { err ->
                Toast.makeText(
                    this@AiKeyBoardService,
                    UiStrings.aiError(describeAiFailure(err)),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /**
     * Приводит текст источника к лимиту эндпоинта. Слишком длинный буфер или
     * пересланное сообщение не должны упираться в 422: берём первые [limit]
     * символов и честно сообщаем об этом, чтобы действие всё равно сработало.
     */
    private fun fitSource(source: String, limit: Int = MAX_AI_TEXT): String {
        if (source.length <= limit) return source
        Toast.makeText(this, UiStrings.textTruncated(limit), Toast.LENGTH_LONG).show()
        return source.take(limit)
    }

    /** Понятный текст ошибки AI-запроса вместо сырого JSON от сервера. */
    private fun describeAiFailure(error: Throwable): String = when {
        error is ApiException && error.code == 422 -> UiStrings.serverRejected
        error is ApiException && error.code == 403 -> UiStrings.aiTierDenied
        error is ApiException && error.code == 401 -> UiStrings.aiInvalidKey
        error is ApiException && error.code == 502 -> UiStrings.aiOffline
        error is java.net.SocketTimeoutException -> UiStrings.aiTimeout
        error is ApiException -> UiStrings.connCode(error.code)
        else -> error.message ?: UiStrings.aiNoNetwork
    }

    /**
     * «Шаблон»: заменяет набранную команду результатом.
     *
     * Готовый текст подставляется локально, без сети. Команды, которым нужны данные
     * или нейросеть (`/crypto`, шаблоны-промпты), выполняет сервер.
     */
    private fun handleTemplate() {
        val before = currentInputConnection
            ?.getTextBeforeCursor(INPUT_SOURCE_LIMIT, 0)
            ?.toString()
            .orEmpty()

        // 1. Набранная команда перед курсором: заменяем её результатом.
        val typed = Templates.extractCommand(before)
        if (typed != null) {
            val template = Templates.find(settingsManager.templates(), typed.command)
            if (template == null) {
                Toast.makeText(this, UiStrings.templateNotFound(typed.command), Toast.LENGTH_SHORT).show()
                return
            }
            applyTemplate(template, typed.typedLength, typed.argument)
            return
        }

        // 2. В поле команды нет — ищем её в выбранном источнике (буфер/сообщение/поле).
        val sourceText = selectedSource.value?.text
        if (sourceText.isNullOrBlank()) {
            Toast.makeText(this, UiStrings.templateTypeCommand, Toast.LENGTH_SHORT).show()
            return
        }
        val match = Templates.commandIn(settingsManager.templates(), sourceText)
        val template = match?.let { Templates.find(settingsManager.templates(), it.command) }
        if (template == null || match == null) {
            Toast.makeText(this, UiStrings.templateSourceNoCommand, Toast.LENGTH_SHORT).show()
            return
        }
        // Источник не меняем: результат вставляется в позицию курсора.
        applyTemplate(template, typedLength = 0, argument = match.argument)
    }

    /** Выполняет шаблон и вставляет результат вместо [typedLength] символов перед курсором. */
    private fun applyTemplate(template: MessageTemplate, typedLength: Int, argument: String = "") {
        if (template.isBuiltin || template.isPrompt) {
            isLoadingAi.value = true
            serviceScope.launch {
                val result = ApiClient.runTemplate(
                    template.command, template.text, template.isPrompt, argument
                )
                isLoadingAi.value = false
                result.onSuccess { text ->
                    replaceTypedCommand(typedLength, text)
                    Toast.makeText(
                        this@AiKeyBoardService,
                        UiStrings.templateApplied(template.command),
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        this@AiKeyBoardService,
                        describeTemplateFailure(err),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            return
        }

        replaceTypedCommand(typedLength, template.text)
    }

    /** Заменяет набранную команду (и пробелы после неё) результатом шаблона. */
    private fun replaceTypedCommand(typedLength: Int, text: String) {
        val ic = currentInputConnection ?: return
        if (typedLength > 0) ic.deleteSurroundingText(typedLength, 0)
        ic.commitText(text, 1)
        updateInputSnippet()
    }

    private fun describeTemplateFailure(error: Throwable): String = when {
        // 502 от /template — не «AI недоступна», а недоступный источник данных.
        error is ApiException && error.code == 502 -> UiStrings.templateServiceDown
        error is ApiException && error.code == 403 -> UiStrings.aiTierDenied
        else -> describeAiFailure(error)
    }

    /** Когда настройки запускались в последний раз — защита от двух окон подряд. */
    private var lastSettingsLaunchAt = 0L

    private fun openSettingsScreen() {
        // И клавиатура, и лонг-пресс могут прийти дважды за миллисекунды:
        // без этой проверки открывалось два экземпляра настроек.
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSettingsLaunchAt < 700L) return
        lastSettingsLaunchAt = now

        // SettingsActivity — ещё и лаунчер приложения. С NEW_TASK без SINGLE_TOP
        // создавался второй экземпляр поверх первого, и «назад» приходилось жать дважды.
        val intent = android.content.Intent(
            this,
            com.aikeybot.keyboard.ui.settings.SettingsActivity::class.java
        ).apply {
            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    /** Вставляет текст и увеличивает счётчик набранных символов. */
    private fun commitTypedText(text: CharSequence, newCursorPosition: Int = 1) {
        currentInputConnection?.commitText(text, newCursorPosition)
        val count = if (text.isEmpty()) 0 else Character.codePointCount(text, 0, text.length)
        if (count > 0) settingsManager.addTypedChars(count)
    }

    private fun insertText(text: String) {
        commitTypedText(text)
        updateInputSnippet()
    }

    /**
     * Полностью заменяет текст в поле ввода результатом действия:
     * стирает всё до и после курсора и вставляет результат.
     */
    private fun replaceAllInput(text: String) {
        val ic = currentInputConnection ?: return
        val limit = 10000
        val before = ic.getTextBeforeCursor(limit, 0)?.length ?: 0
        val after = ic.getTextAfterCursor(limit, 0)?.length ?: 0
        if (before > 0 || after > 0) {
            ic.deleteSurroundingText(before, after)
        }
        ic.commitText(text, 1)
        updateInputSnippet()
    }

    /** Обновляет чипс «Поле ввода» (текст до курсора) и синхронизирует выбор. */
    private fun updateInputSnippet() {
        // В собственных настройках не дёргаем InputConnection и не считаем подсказки.
        if (isOwnAppInput) {
            suggestions.value = emptyList()
            return
        }
        // Здесь читаем только короткое превью для чипса. Полный текст берётся один раз —
        // при выборе источника (см. [resolveSource]). Раньше на каждое движение курсора
        // читалось 600 символов, и стоимость нажатия росла вместе с длиной текста.
        val before = currentInputConnection?.getTextBeforeCursor(INPUT_PREVIEW_LIMIT, 0)?.toString().orEmpty()
        val text = before.trim().takeIf { it.isNotEmpty() }
        inputSnippet.value = text
        // Поле опустело — выбранный источник «Поле ввода» больше не актуален
        // (иначе чипс оказался бы выключенным и выбор нельзя было бы снять).
        if (selectedSource.value?.type == SourceType.INPUT && text == null) {
            selectedSource.value = null
        }
        // Один read на изменение выделения вместо двух-трёх.
        updateSuggestionsFor(before.takeLastWhile { it.isLetter() })
    }

    /**
     * Текст выбранного источника. Для «Поля ввода» полный текст читается только
     * в момент выбора (снимок до 4000 символов): в ленте показывается короткое превью,
     * а не весь текст, поэтому ввод остаётся дешёвым.
     */
    private fun resolveSource(source: SourceSelection): SourceSelection {
        if (source.type != SourceType.INPUT) return source
        val full = currentInputConnection
            ?.getTextBeforeCursor(INPUT_SOURCE_LIMIT, 0)
            ?.toString()
            ?.trim()
        return if (full.isNullOrEmpty()) source else SourceSelection(SourceType.INPUT, full)
    }

    /** Выбор источника в нижней ленте: повторный тап по тому же чипсу снимает выбор. */
    private fun toggleSource(source: SourceSelection) {
        val current = selectedSource.value
        val same = current != null &&
            current.type == source.type &&
            (source.type == SourceType.INPUT || current.text == source.text)
        selectedSource.value = if (same) null else resolveSource(source)
    }

    /** Текущее слово до курсора — по нему подбираются подсказки. */
    private fun currentWordPrefix(): String {
        val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: return ""
        return before.takeLastWhile { it.isLetter() }
    }

    private fun updateSuggestions() {
        updateSuggestionsFor(currentWordPrefix())
    }

    private fun updateSuggestionsFor(prefix: String) {
        val predictor = predictorForCurrentLanguage()
        if (predictor == null) {
            // Язык без словаря: подсказок и автозамены нет, пока пакет не скачан.
            lastSuggestionPrefix = prefix
            pendingTypo = null
            suggestions.value = emptyList()
            return
        }
        // Граница слова (пробел, точка, запятая): подсказок по префиксу нет,
        // зато можно мягко предложить исправление опечатки.
        if (prefix.isEmpty()) {
            lastSuggestionPrefix = prefix
            pendingTypo = null
            val typo = correctionCandidate(predictor)
            pendingTypo = typo
            if (typo != null) {
                suggestions.value = listOf(typo.corrected)
                return
            }
            // После пробела подсказываем следующее слово по биграммам корпуса.
            val previous = previousWordBeforeCursor()
            val next = if (previous != null) predictor.nextWords(previous, 3) else emptyList()
            suggestions.value = next
            return
        }
        // Не пересчитываем подсказки, если слово не изменилось (курсор внутри слова).
        if (prefix == lastSuggestionPrefix) return
        lastSuggestionPrefix = prefix
        pendingTypo = null

        val suggestionsNow = predictor.suggest(prefix, 4).toMutableList()

        // Исправление показываем ещё во время набора, не дожидаясь пробела.
        if (prefix.length >= 3 && settingsManager.isAutocorrectEnabled) {
            val corrected = predictor.correctionFor(prefix)
            if (corrected != null && !corrected.equals(prefix, ignoreCase = true)) {
                pendingTypo = TypoFix(prefix, corrected, '\u0000')
                suggestionsNow.removeAll { it.equals(corrected, ignoreCase = true) }
                suggestionsNow.add(0, corrected)
            }
        }
        suggestions.value = predictor.orderSuggestions(suggestionsNow)
    }

    /** Последнее слово перед курсором (для биграмм), без пунктуации. */
    private fun previousWordBeforeCursor(): String? {
        val before = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString() ?: return null
        val trimmed = before.trimEnd().trimEnd { !it.isLetter() }
        val word = trimmed.takeLastWhile { it.isLetter() }
        return word.lowercase().takeIf { it.length >= 2 }
    }

    /**
     * Ищет опечатку в последнем законченном слове.
     *
     * Слово считается законченным, если за ним идёт пробел или знак препинания.
     * Возвращаем кандидата только когда настройка включена и слово не из словаря.
     */
    private fun correctionCandidate(predictor: WordPredictor): TypoFix? {
        if (!settingsManager.isAutocorrectEnabled) return null
        val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString() ?: return null
        if (before.length < 2) return null
        val boundary = before.last()
        val isBoundary = boundary.isWhitespace() || boundary in ".!?,;:"
        if (!isBoundary) return null

        val word = before.dropLast(1).takeLastWhile { it.isLetter() }
        if (word.length < 3) return null
        val corrected = predictor.correctionFor(word) ?: return null
        return TypoFix(original = word, corrected = corrected, boundary = boundary)
    }

    /** Автозаглавная: пустое поле или после . ! ? */
    private fun isAutoCapContext(ic: InputConnection): Boolean {
        val before = ic.getTextBeforeCursor(4, 0)?.toString() ?: return true
        return KeyboardTextRules.isAutoCapContext(before)
    }

    /**
     * Раз в сутки [TEMPLATE_SYNC_INTERVAL_MS] отправляет шаблоны клавиатуры на сервер,
     * чтобы автоответчик мог использовать их в ответах ИИ. Ошибка сети не критична:
     * при следующем открытии клавиатуры попробуем снова.
     */
    private fun maybeSyncTemplates() {
        val now = System.currentTimeMillis()
        if (now - settingsManager.lastTemplateSyncAt < TEMPLATE_SYNC_INTERVAL_MS) return
        settingsManager.lastTemplateSyncAt = now
        serviceScope.launch {
            val payload = settingsManager.templates().map {
                KeyboardTemplateItem(command = it.command, text = it.text, is_prompt = it.isPrompt)
            }
            ApiClient.syncTemplates(payload).onFailure {
                settingsManager.lastTemplateSyncAt = 0L
            }
        }
    }

    /** Регистрация в полёте — чтобы не плодить параллельные запросы ключа. */
    private var apiKeyRegistrationInFlight = false

    /**
     * Персональный ключ устройства вместо общего ключа из сборки.
     *
     * Общего ключа в APK больше нет: при первом запуске (или после очистки данных)
     * приложение получает свой постоянный ключ и хранит его в настройках.
     */
    private fun ensureApiKey() {
        // Сервер мог отвергнуть старый ключ (например, после смены схемы авторизации):
        // тогда регистрируемся заново, иначе клавиатура молча получала бы 401.
        val rejected = ApiClient.apiKeyInvalid
        if (settingsManager.apiKey.isNotBlank() && !rejected) return
        if (apiKeyRegistrationInFlight) return
        if (rejected) {
            ApiClient.apiKeyInvalid = false
            settingsManager.apiKey = ""
        }
        apiKeyRegistrationInFlight = true
        ApiClient.baseUrl = settingsManager.serverUrl
        ApiClient.deviceId = settingsManager.deviceId
        serviceScope.launch {
            ApiClient.registerDevice()
                .onSuccess { key ->
                    if (key.isNotBlank()) {
                        settingsManager.apiKey = key
                        syncApiClient()
                    }
                }
            apiKeyRegistrationInFlight = false
        }
    }

    private fun syncApiClient() {
        ApiClient.baseUrl = settingsManager.serverUrl
        ApiClient.apiKey = settingsManager.apiKey
        ApiClient.deviceId = settingsManager.deviceId
        ApiClient.deviceToken = settingsManager.deviceToken
    }

    /** Подставляет слово-подсказку вместо набранного префикса. */
    private fun applySuggestion(word: String) {
        val ic = currentInputConnection ?: return
        // Нажали предложенное исправление опечатки — меняем слово целиком.
        val typo = pendingTypo
        if (typo != null && typo.corrected == word) {
            val boundaryLength = if (typo.boundary == '\u0000') 0 else 1
            ic.deleteSurroundingText(typo.original.length + boundaryLength, 0)
            val suffix = if (typo.boundary == '\u0000') {
                if (settingsManager.isTextAutomationEnabled) " " else ""
            } else {
                typo.boundary.toString()
            }
            ic.commitText("${typo.corrected}$suffix", 1)
            pendingTypo = null
            suggestions.value = emptyList()
            updateInputSnippet()
            return
        }
        val prefix = currentWordPrefix()
        // Решаем про заглавную до удаления префикса: иначе курсор окажется
        // в начале слова, и любая подсказка станет «Заглавной».
        val autoCap = settingsManager.isTextAutomationEnabled && isAutoCapContext(ic)
        if (prefix.isNotEmpty()) {
            ic.deleteSurroundingText(prefix.length, 0)
        }
        val text = if (autoCap) capitalizeFirst(word) else word
        val suffix = if (settingsManager.isTextAutomationEnabled) " " else ""
        ic.commitText("$text$suffix", 1)
        suggestions.value = emptyList()
        updateInputSnippet()
    }

    private fun checkClipboard() {
        // В своих формах буфер не нужен: лишние обращения к системе при каждом старте ввода.
        if (isOwnAppInput) {
            clipboardSnippet.value = null
            return
        }
        // Буфер отслеживаем всегда: это основной источник Smart Reply.

        // Системный буфер обмена (входящий контекст диалога теперь приходит отдельным
        // списком из MessengerAccessibilityService, см. collectAsState выше).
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

    /** Пришла новая геометрия клавиш — запоминаем и (пере)собираем движок. */
    private fun onSwipeGeometry(keys: List<SwipeKey>) {
        // В своих формах свайп-набор не нужен: не собираем движок на 70k слов.
        if (isOwnAppInput) return
        if (!settingsManager.isSwipeTypingEnabled || keys.isEmpty()) return
        if (keys == swipeKeys) return
        swipeKeys = keys
        buildSwipeEngine()
    }

    /**
     * Создаёт движок свайп-набора в фоне (словарь ~70k слов) и публикует контроллер.
     * Точка замены движка (AnySoftKeyboard ↔ CleverKeys) — [SwipeTypingProvider].
     */
    private fun buildSwipeEngine() {
        if (isOwnAppInput) return
        if (!settingsManager.isSwipeTypingEnabled) return
        if (swipeKeys.isEmpty() || swipeBuildInProgress) return

        val language = currentLayout.value.languageId ?: "ru"
        val words = swipeWordsFor(language)
        if (words.isEmpty()) return
        if (swipeBuiltForKeys == swipeKeys &&
            swipeBuiltForLanguage == language &&
            swipeControllerState.value != null
        ) {
            return
        }

        val keys = swipeKeys
        swipeBuildInProgress = true

        val minSwipeDistancePx = 24f * resources.displayMetrics.density

        serviceScope.launch(Dispatchers.Default) {
            val engine = SwipeTypingProvider.create(SwipeEngineType.ANYSOFT_KEYBOARD, keys)
            if (engine != null) engine.setDictionary(words)
            withContext(Dispatchers.Main) {
                swipeBuildInProgress = false
                if (engine != null) {
                    swipeBuiltForKeys = keys
                    swipeBuiltForLanguage = language
                    swipeControllerState.value = SwipeGestureController(
                        engine = engine,
                        // Свайп — это начало нового слова; в середине слова не включаем.
                        canStart = { currentWordPrefix().isEmpty() },
                        minPoints = 3,
                        minTotalDistancePx = minSwipeDistancePx
                    )
                }
                // Геометрия могла измениться, пока шла сборка (поворот/смена раскладки).
                if (swipeKeys != keys) buildSwipeEngine()
            }
        }
    }

    private fun loadSwipeWords(): List<WordEntry> = try {
        val base = assets.open("swipe/dictionary.txt").bufferedReader().useLines { lines ->
            SwipeDictionary.parse(lines)
        }
        val forms = assets.open("swipe/dictionary_forms.txt").bufferedReader().useLines { lines ->
            SwipeDictionary.parse(lines)
        }
        base + forms
    } catch (e: Exception) {
        emptyList()
    }

    private fun loadLemmaWords(): Set<String> = try {
        assets.open("swipe/dictionary_lemmas.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { it.lowercase() }
                .toSet()
        }
    } catch (_: Exception) {
        emptySet()
    }

    /** Двигает курсор по строке, не вставляя символы. */
    private fun moveCursor(direction: Int) {
        val ic = currentInputConnection ?: return
        val keyCode = if (direction < 0) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT
        } else {
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT
        }
        ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode))
        ownAppAutoCap = null
        updateShiftVisual()
        updateInputSnippet()
    }

    private fun insertTopSwipeCandidate(candidates: List<String>) {
        val word = candidates.firstOrNull() ?: return
        val ic = currentInputConnection ?: return
        // В начале предложения свайп-слово тоже пишем с заглавной.
        val text = if (settingsManager.isTextAutomationEnabled && isAutoCapContext(ic)) {
            capitalizeFirst(word)
        } else {
            word
        }
        val suffix = if (settingsManager.isTextAutomationEnabled) " " else ""
        commitTypedText("$text$suffix")
    }

    /**
     * Пользователь выбрал язык в системном списке (или глобусом в навигационной панели).
     * Уважаем выбор: включаем язык в настройках и переключаем раскладку.
     */
    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        // Сервис ещё мог не создать настройки — тогда пропускаем.
        if (!::settingsManager.isInitialized) return
        val language = LanguageDetector.byLocale(newSubtype.languageTag) ?: return
        val id = language.languageId ?: return
        if (id !in settingsManager.enabledLanguages) {
            settingsManager.enabledLanguages = settingsManager.enabledLanguages + id
        }
        currentLayout.value = language
        rememberCurrentLanguage()
        refreshSuggestionsAfterLanguageChange()
    }

    /**
     * Слова для свайпа на языке: RU/EN — вшитый словарь, остальные — скачанный
     * пакет. Без пакета свайп для языка просто не включается.
     */
    private fun swipeWordsFor(language: String): List<WordEntry> = when (language) {
        "ru", "en" -> if (bundledWordsLoaded) bundledWords else emptyList()
        else -> LanguagePacks.words(filesDir, language)
    }

    /** Запоминаем выбор языка, чтобы после перезапуска клавиатура открылась на нём. */
    private fun rememberCurrentLanguage() {
        val id = currentLayout.value.languageId ?: return
        settingsManager.lastLanguage = id
        // Ручной выбор запоминаем и для текущего приложения.
        settingsManager.rememberLanguageForApp(currentInputPackage, id)
    }

    /** Язык, который пользователь вручную выбирал в этом приложении (если ещё включён). */
    private fun rememberedLanguageForApp(enabled: Set<String>): KeyboardLayoutType? {
        val id = settingsManager.languageForApp(currentInputPackage) ?: return null
        val language = KeyboardLayoutType.values().firstOrNull { it.languageId == id } ?: return null
        if (id !in enabled || language == currentLayout.value) return null
        return language
    }

    /**
     * Предиктор для текущего языка: RU/EN вшиты в APK, остальные берутся из
     * скачанного пакета. Пока пакета нет — подсказок для языка просто не будет.
     */
    private fun predictorForCurrentLanguage(): WordPredictor? {
        val language = currentLayout.value.languageId
        if (language == null || language == "ru" || language == "en") return wordPredictor
        return LanguagePacks.predictor(filesDir, language)
    }

    /** После смены языка подсказки нужно пересчитать, а не оставлять старые. */
    private fun refreshSuggestionsAfterLanguageChange() {
        lastSuggestionPrefix = null
        updateSuggestions()
        buildSwipeEngine()
    }

    /**
     * Мягкое автоопределение языка для поля: подсказка локали важнее письменности.
     * Переключаем только на включённый язык и только если он отличается от текущего.
     */
    private fun autoDetectLanguage(info: EditorInfo?) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(AUTODETECT_TEXT, 0)?.toString()
        val hints = ArrayList<String>()
        val locales = info?.hintLocales
        if (locales != null) {
            for (index in 0 until locales.size()) {
                hints.add(locales.get(index).language)
            }
        }
        val enabled = settingsManager.enabledLanguages
        val detected = LanguageDetector.detect(
            textBeforeCursor = before,
            hintLocales = hints,
            enabledIds = enabled,
            current = currentLayout.value
        ) ?: rememberedLanguageForApp(enabled)
        if (detected != null) {
            currentLayout.value = detected
            rememberCurrentLanguage()
            refreshSuggestionsAfterLanguageChange()
        }
    }

    override fun onFinishInput() {
        super.onFinishInput()
        settingsManager.flushTypedChars()
    }

    override fun onDestroy() {
        settingsManager.flushTypedChars()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        // Отменяем фоновые корутины — иначе они удерживают сервис и его данные.
        serviceScope.cancel()
        try {
            clipboardManager.removePrimaryClipChangedListener(clipboardListener)
        } catch (_: Exception) {
            // Игнорируем: сервис мог быть уничтожен до инициализации.
        }
        try {
            if (::voiceRecorder.isInitialized) voiceRecorder.release()
        } catch (_: Exception) {
        }
        store.clear()
        super.onDestroy()
    }
}
