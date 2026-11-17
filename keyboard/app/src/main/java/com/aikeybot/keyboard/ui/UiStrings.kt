package com.aikeybot.keyboard.ui

import com.aikeybot.keyboard.data.CustomStyles
import com.aikeybot.keyboard.data.Templates
import java.util.Locale

/** Ступень литературного счётчика: порог и название книги. */
data class LiteraryMilestone(val at: Long, val title: String)

/**
 * Все строки интерфейса в одном месте.
 * Пока два языка: русский (по умолчанию) и английский — выбор по системной локали.
 * Чтобы добавить язык, достаточно расширить [tr].
 */
object UiStrings {

    private fun tr(ru: String, en: String): String =
        if (Locale.getDefault().language.equals("en", ignoreCase = true)) en else ru

    // ---------- Настройки ----------
    val settingsTitle get() = tr("Настройки AiKeyBot", "AiKeyBot Settings")
    val devModeTitle get() = tr("AiKeyBot ⚙️ [DEV-MODE]", "AiKeyBot ⚙️ [DEV-MODE]")
    val devModeUnlocked get() = tr("🔓 Режим разработчика активирован!", "🔓 Developer mode enabled!")
    val systemCategory get() = tr("Системная интеграция", "System integration")
    val enableKeyboard get() = tr("Включить клавиатуру в системе", "Enable the keyboard")
    val enableKeyboardSub get() = tr("Открыть настройки методов ввода Android", "Open Android input settings")
    val accessibility get() = tr("Авточтение чатов (Accessibility)", "Auto-read chats (Accessibility)")
    val accessibilitySub get() =
        tr("Позволяет предлагать ответы без ручного копирования", "Suggests replies without manual copying")
    val apiCategory get() = tr("Подключение к API-серверу", "API server connection")

    // ---------- Тариф ----------
    val tariffCurrent get() = tr("Ваш текущий тариф:", "Your current plan:")
    val tariffPro get() = tr("Тариф PRO ✨", "PRO plan ✨")
    val tariffStart get() = tr("Тариф START 🚀", "START plan 🚀")
    val enableStart get() = tr("Включить START", "Switch to START")
    val enablePro get() = tr("Включить PRO", "Switch to PRO")
    val goPro get() = tr("Перейти на PRO (100 ₽)", "Upgrade to PRO (100 ₽)")
    val activeUnlimited get() = tr("Активен безлимит", "Unlimited active")
    val proBenefits get() = tr(
        "Вам доступно всё: Whisper STT без ограничений, Smart Reply, стили, шаблоны-промпты, поиск и AI-секретарь в Telegram.",
        "Everything is included: unlimited Whisper STT, Smart Reply, styles, prompt templates, web search and the Telegram AI secretary."
    )
    val startBenefits get() = tr(
        "Вам доступны: проверка орфографии и пунктуации, перевод, быстрые ответы и шаблоны команд.",
        "Included: spelling and punctuation check, translation, quick replies and command templates."
    )
    val tierChangeTitle get() = tr("Смена тарифа", "Plan change")

    // ---------- Карточки ----------
    val hapticsCategory get() = tr("Тактильный отклик (Haptics)", "Haptic feedback")
    val hapticsLabel get() = tr("Виброотклик при нажатии клавиш", "Vibration on key press")
    val hapticsStrength get() = tr("Сила вибрации:", "Vibration strength:")
    val aiCategory get() = tr("Настройки AI и стили", "AI and style settings")
    val autoEmoji get() = tr("Авто-эмодзи при диктовке (Whisper)", "Auto-emoji for dictation (Whisper)")
    val togglesCategory get() = tr("Переключатели", "Toggles")
    val hapticsOff get() =
        tr("Включите вибрацию в блоке «Переключатели»", "Enable vibration in the Toggles block")
    val customStyleTitleLabel get() = tr("Название стиля", "Style name")
    val customStyleTitlePlaceholder get() = tr("Например: Дружелюбный продавец", "e.g. Friendly seller")
    val customPromptLabel get() =
        tr("Промпт стиля (опционально)", "Style prompt (optional)")
    val customPromptPlaceholder get() =
        tr("Например: Отвечай саркастично, но с юмором", "e.g. Reply with light sarcasm")
    val searchEngineLabel get() =
        tr("Поисковик для кнопки «Найти в интернете»:", "Search engine for “Search the web”:")
    val swipeTyping get() = tr("Свайп-набор (скольжение по клавишам)", "Swipe typing")
    val messageCapture get() = tr("Перехват сообщений из мессенджеров", "Message capture from messengers")
    val autocorrect get() = tr("Автозамена опечаток", "Typo correction")
    val languagesTitle get() = tr("Языки ввода", "Input languages")
    val dictionaryInstalled get() = tr("Словарь загружен", "Dictionary installed")
    val dictionaryMissing get() = tr("Словарь не загружен", "Dictionary not installed")
    val dictionaryLoading get() = tr("Загрузка…", "Downloading…")
    val dictionaryDownload get() = tr("Загрузить", "Download")
    val dictionaryRemove get() = tr("Удалить", "Remove")
    val dictionaryUpdate get() = tr("Обновить", "Update")
    val dictionaryUpToDate get() = tr(
        "Словарь уже актуален",
        "The dictionary is already up to date"
    )
    val dictionaryDownloaded get() = tr(
        "Словарь загружен — подсказки и свайп работают",
        "Dictionary installed - suggestions and swipe are ready"
    )
    val dictionaryRemoved get() = tr("Словарь удалён", "Dictionary removed")
    val dictionaryFailed get() = tr(
        "Не удалось скачать словарь. Проверьте интернет и попробуйте ещё раз.",
        "Could not download the dictionary. Check your connection and try again."
    )
    val resetSection get() = tr("Сбросить раздел", "Reset section")
    val enableKeyboardWarning get() = tr(
        "Клавиатура не включена: откройте системные настройки и разрешите AiKeyBot — без этого ввод не работает.",
        "The keyboard is off: enable AiKeyBot in system settings, otherwise typing will not work."
    )
    val accessibilityWarning get() = tr(
        "Спец. возможности выключены: подсказки из мессенджеров не работают.",
        "Accessibility is off: messenger suggestions will not work."
    )
    val connectionNoneSummary get() = tr("не подключено", "not connected")
    val connectionOkSummary get() = tr("подключено", "connected")
    fun hapticsStrengthSummary(strength: Int) = tr("Сила $strength из 3", "Strength $strength of 3")
    val languagesHint get() = tr(
        "Глобус 🌐 переключает только включённые языки. Хотя бы один должен остаться.",
        "The 🌐 globe cycles only enabled languages. At least one must stay enabled."
    )
    val textAutomation get() = tr("Автозаглавная и пробелы", "Auto caps and spaces")
    val textAutomationHint get() = tr(
        "Автоматически делать заглавную после точки и вставлять пробел после подсказки. Выключено — только вручную.",
        "Automatically capitalize after a period and add a space after a suggestion. Off — manual only."
    )

    val autocorrectHint get() = tr(
        "Показывать исправление слова в ленте подсказок; замена — по нажатию.",
        "Offer a fix for a mistyped word in the suggestion strip; tap to replace."
    )
    val messageCaptureHint get() = tr(
        "Читать входящие в Telegram, VK и других мессенджерах, чтобы предлагать ответы. Выключите — клавиатура не будет читать переписку.",
        "Read incoming messages in Telegram, VK and other messengers to suggest replies. Turn off and the keyboard will not read your chats."
    )

    // ---------- Правовой экран ----------
    val legalTitle get() = tr("Правовая информация", "Legal information")
    val legalLead get() = tr(
        "Нажимая «Продолжить», вы принимаете и соглашаетесь с:",
        "By tapping Continue, you accept and agree to:"
    )
    val legalContinue get() = tr("Продолжить", "Continue")
    val legalSupport get() = tr(
        "Поддержка: vkmoto@gmail.com · +7 938 404-44-19",
        "Support: vkmoto@gmail.com · +7 938 404-44-19"
    )
    val legalSubtitle get() = tr(
        "Перед началом работы примите документы AiKeyBot.",
        "Before you start, please review the AiKeyBot documents."
    )
    val legalOffer get() = tr("Публичная оферта", "Public Offer")
    val legalOfferHint get() = tr("Условия сервиса, оплата и возврат", "Service terms, payment and refunds")
    val legalPrivacy get() = tr("Политика обработки данных", "Privacy Policy")
    val legalPrivacyHint get() = tr("Какие данные и зачем мы обрабатываем", "What data we process and why")
    val legalConsent get() = tr("Согласие на обработку данных", "Personal Data Consent")
    val legalConsentHint get() = tr("Отдельное согласие на обработку", "Separate processing consent")
    val legalBrowserHint get() = tr(
        "Документы откроются в браузере.",
        "Documents will open in your browser."
    )

    // ---------- Тема ----------
    val themeTitle get() = tr("Тема оформления", "Appearance")
    val themeSystem get() = tr("Как в системе", "System")
    val themeLight get() = tr("Светлая", "Light")
    val themeDark get() = tr("Тёмная", "Dark")
    val themeHint get() = tr(
        "По умолчанию — как в системе. Выбор применяется к клавиатуре и настройкам.",
        "Defaults to the system setting. Applies to the keyboard and settings."
    )

    // ---------- Счётчик символов и литературные ступени ----------
    val counterTitle get() = tr("🖨 Пишущая машинка", "🖨 Typewriter")

    /** Книги по возрастанию объёма (примерно, с пробелами/иероглифами). */
    val literaryMilestones: List<LiteraryMilestone>
        get() = listOf(
            LiteraryMilestone(0, tr("Чистый лист", "Blank page")),
            LiteraryMilestone(5_000, tr("Дао дэ цзин", "Tao Te Ching")),
            LiteraryMilestone(10_000, tr("Сказка о рыбаке и рыбке", "The Tale of the Fisherman and the Fish")),
            LiteraryMilestone(30_000, tr("Маленький принц", "The Little Prince")),
            LiteraryMilestone(50_000, tr("Муму", "Mumu")),
            LiteraryMilestone(165_000, tr("Евгений Онегин", "Eugene Onegin")),
            LiteraryMilestone(210_000, tr("Капитанская дочка", "The Captain's Daughter")),
            LiteraryMilestone(730_000, tr("Сон в красном тереме", "Dream of the Red Chamber")),
            LiteraryMilestone(749_000, tr("Мастер и Маргарита", "The Master and Margarita")),
            LiteraryMilestone(1_070_000, tr("Преступление и наказание", "Crime and Punishment")),
            LiteraryMilestone(1_200_000, tr("Дон Кихот", "Don Quixote")),
            LiteraryMilestone(2_967_000, tr("Война и мир", "War and Peace")),
        )

    fun counterSummary(total: String, pages: Long): String = tr(
        "$total символов. Это ~$pages страниц книги; машинка не устала.",
        "$total characters. That's ~$pages book pages; the typewriter isn't tired."
    )

    fun counterNext(title: String, remaining: String): String = tr(
        "До «$title» осталось $remaining символов",
        "$remaining characters to go until “$title”"
    )

    val counterMax get() = tr(
        "Вы перепечатали «Войну и мир». Дальше — только бессмертие.",
        "You have retyped War and Peace. Only immortality remains."
    )

    fun counterStep(title: String, count: String?): String = tr(
        if (count == null) "Ступень: «$title»" else "Ступень: «$title» · ≈$count",
        if (count == null) "Level: “$title”" else "Level: “$title” · ≈$count"
    )

    // ---------- Верхняя лента ----------
    val fix get() = tr("Исправить текст", "Fix text")
    val smartReply get() = tr("Быстрый ответ", "Smart Reply")
    val webSearch get() = tr("Найти в интернете", "Search the web")
    val place get() = tr("Место", "Place")
    val translate get() = tr("Перевод", "Translate")
    val style get() = tr("Стилизация", "Style")
    val settings get() = tr("Настройки", "Settings")

    // ---------- Нижняя лента ----------
    val bufferEmpty get() = tr("Буфер пуст", "Clipboard empty")
    val inputField get() = tr("Поле ввода", "Input field")
    val voice get() = tr("Голос", "Voice")
    val recordingShort get() = tr("Запись…", "Recording…")

    // ---------- Шторки ----------
    val toneTitle get() = tr("🎭 Выберите тон сообщения", "🎭 Choose the message tone")
    val translateTitle get() = tr("🌐 Перевести текст на", "🌐 Translate into")
    val smartReplyTitle get() = tr("💡 Варианты быстрого ответа", "💡 Quick reply options")
    val emojiTitle get() = tr("😊 Эмодзи", "😊 Emoji")
    val placesTitle get() = tr("📍 Выберите место", "📍 Choose a place")
    val close get() = tr("Закрыть", "Close")
    val edit get() = tr("Изменить", "Edit")
    val myStyles get() = tr("Мои стили", "My styles")
    val addStyle get() = tr("Добавить стиль", "Add style")
    val openStyles get() = tr("Открыть", "Open")
    val noStyles get() = tr("Стилей пока нет", "No styles yet")
    val styleLimitReached get() = tr("Можно до 10 стилей", "Up to 10 styles")
    val deleteStyle get() = tr("Удалить", "Delete")
    val newStyle get() = tr("Новый стиль", "New style")
    val editStyle get() = tr("Стиль", "Style")
    val styleSaved get() = tr("Стиль сохранён", "Style saved")
    val styleDeleted get() = tr("Стиль удалён", "Style deleted")
    val styleTitleLimit get() =
        tr("До ${CustomStyles.MAX_TITLE_LENGTH} символов", "Up to ${CustomStyles.MAX_TITLE_LENGTH} characters")
    val styleTitleRequired get() =
        tr("Укажите название — по нему стиль выбирается в списке", "Enter a name — the style is picked by it")
    val stylePromptLimit get() =
        tr("До ${CustomStyles.MAX_PROMPT_LENGTH} символов", "Up to ${CustomStyles.MAX_PROMPT_LENGTH} characters")
    val styleTitleTooLong get() = tr(
        "Название длиннее ${CustomStyles.MAX_TITLE_LENGTH} символов — лишнее обрежется при сохранении",
        "The name is longer than ${CustomStyles.MAX_TITLE_LENGTH} characters — it will be trimmed on save"
    )
    val stylePromptTooLong get() = tr(
        "Промпт длиннее ${CustomStyles.MAX_PROMPT_LENGTH} символов — лишнее обрежется при сохранении",
        "The prompt is longer than ${CustomStyles.MAX_PROMPT_LENGTH} characters — it will be trimmed on save"
    )
    val styleSaveHint get() = tr(
        "Текст сохраняется по кнопке «Сохранить», «Назад» или «Готово» — во время набора ничего не отправляется.",
        "The text is saved by “Save”, “Back” or “Done” — nothing is sent while you type."
    )
    val confirmDeleteTitle get() = tr("Удалить стиль?", "Delete the style?")
    fun confirmDeleteStyle(name: String) =
        tr("Стиль «$name» будет удалён. Это действие нельзя отменить.", "The style “$name” will be deleted. This cannot be undone.")
    val yesDelete get() = tr("Удалить", "Delete")
    val save get() = tr("Сохранить", "Save")
    val cancel get() = tr("Отмена", "Cancel")
    val back get() = tr("Назад", "Back")
    val choose get() = tr("Выбрать", "Choose")

    // ---------- Подписка PRO ----------
    val subscriptionTitle get() = tr("Подписка PRO", "PRO subscription")
    val subscriptionOpen get() = tr("Открыть", "Open")
    val subscriptionHint get() = tr(
        "PRO привязан к устройству: 100 ₽ в месяц или 1000 ₽ в год. Telegram не нужен.",
        "PRO is bound to the device: 100 ₽/month or 1000 ₽/year. No Telegram needed."
    )
    val subscriptionActive get() = tr("PRO активен", "PRO active")
    val subscriptionInactive get() = tr("Тариф START", "START plan")
    fun subscriptionUntil(date: String) = tr("PRO до $date", "PRO until $date")
    val subscriptionMonth get() = tr("1 месяц — 100 ₽", "1 month — 100 ₽")
    val subscriptionYear get() = tr("1 год — 1000 ₽", "1 year — 1000 ₽")
    val subscriptionCheckPayment get() = tr("Я оплатил — проверить", "I paid — check")
    val subscriptionPaid get() = tr("Оплата получена, PRO активирован", "Payment received, PRO activated")
    val subscriptionPending get() = tr("Оплата ещё не пришла. Попробуйте через минуту.", "Payment not received yet. Try again in a minute.")
    val subscriptionLinkError get() = tr("Не удалось создать заказ на оплату", "Could not create the payment order")
    val subscriptionRecoveryTitle get() = tr("Код восстановления", "Recovery code")
    val subscriptionRecoveryHint get() = tr(
        "Сохраните код: он переносит PRO на новый телефон после переустановки или поломки.",
        "Save the code: it moves PRO to a new phone after reinstall or replacement."
    )
    val subscriptionRecoveryEmpty get() = tr("Появится после первой оплаты", "Appears after the first payment")
    val subscriptionRecoverLabel get() = tr("Ввести код восстановления", "Enter a recovery code")
    val subscriptionRecoverButton get() = tr("Восстановить", "Restore")
    val subscriptionRecovered get() = tr("PRO перенесён на это устройство", "PRO moved to this device")
    val subscriptionRecoverCodeNotFound get() = tr("Код не найден — проверьте символы", "Code not found — check the characters")
    val subscriptionRecoverUsed get() = tr("Код уже использован. Новый выдаётся после следующего платежа.", "The code was already used. A new one is issued after the next payment.")
    val subscriptionRecoverInactive get() = tr("На устройстве, к которому привязан код, подписка не активна", "The subscription on the original device is not active")
    val ownerTitle get() = tr("Устройство владельца", "Owner device")
    val ownerHint get() = tr(
        "Владелец — первое подключившееся устройство. После переустановки или смены телефона получите код в боте (/owner) и введите его здесь — переключатель PRO/START вернётся на это устройство.",
        "The owner is the first registered device. After reinstall or a new phone, get a code in the bot (/owner) and enter it here to bring the PRO/START switch to this device."
    )
    val ownerClaim get() = tr("Стать владельцем", "Become owner")
    val ownerClaimed get() = tr("Это устройство теперь устройство владельца", "This device is now the owner device")
    val ownerCodeNotFound get() = tr("Код не найден — проверьте символы", "Code not found — check the characters")
    val ownerCodeUsed get() = tr("Код уже использован — получите новый в боте", "Code already used — get a new one in the bot")
    val ownerCodeExpired get() = tr("Код истёк — получите новый в боте", "Code expired — get a new one in the bot")
    val deviceIdLabel get() = tr("ID устройства", "Device ID")

    // ---------- Шаблоны ----------
    val template get() = tr("Шаблон", "Template")
    val templatesTitle get() = tr("Работа с шаблонами", "Templates")
    val templatesOpen get() = tr("Открыть", "Open")
    val templatesHint get() = tr(
        "Наберите команду в любом чате и нажмите «Шаблон» в ленте клавиатуры — команда заменится результатом.",
        "Type a command in any chat and tap «Template» in the keyboard strip — the command is replaced by the result."
    )
    val templatesEmpty get() = tr("Своих шаблонов пока нет", "No custom templates yet")
    val botLinkTitle get() = tr("Связь с ботом", "Bot connection")
    val botLinkLinked get() = tr("Связано", "Linked")
    val botLinkNotLinked get() = tr("Не связано", "Not linked")
    val botLinkHint get() = tr(
        "Код выдаёт бот: /start → 🔗 Связать клавиатуру. После привязки шаблоны этого устройства сможет использовать автоответчик.",
        "The bot gives the code: /start → 🔗 Link keyboard. After that the auto-responder can use this device's templates."
    )
    val botLinkCodeLabel get() = tr("Код из бота", "Code from the bot")
    val botLinkButton get() = tr("Связать", "Link")
    val botLinkOk get() = tr("Клавиатура связана с ботом", "Keyboard linked to the bot")
    val botLinkNotFound get() = tr("Код не найден — проверьте, что скопировали его из бота", "Code not found — check that you copied it from the bot")
    val botLinkUsed get() = tr("Этот код уже использован — получите новый в боте", "This code was already used — get a new one in the bot")
    val botLinkExpired get() = tr("Код истёк (15 минут) — получите новый в боте", "The code expired (15 minutes) — get a new one in the bot")
    val templateAdd get() = tr("Добавить шаблон", "Add template")
    val templateEditTitle get() = tr("Шаблон", "Template")
    val templateNewTitle get() = tr("Новый шаблон", "New template")
    val templateCommandLabel get() = tr("Команда", "Command")
    val templateCommandPlaceholder get() = tr("Например: /hello", "e.g. /hello")
    val templateTextLabel get() = tr("Текст на замену", "Replacement text")
    val templatePromptLabel get() = tr("Промпт для AI", "AI prompt")
    val templateTextPlaceholder get() = tr("Что подставить вместо команды", "What to insert instead of the command")
    fun templateCharsUsed(used: Int, limit: Int) =
        tr("$used / $limit символов", "$used / $limit characters")
    fun templateTruncated(limit: Int) = tr(
        "Текст длиннее $limit символов — сохранён обрезанный вариант",
        "The text is longer than $limit characters — the truncated version was saved"
    )
    val templatePromptPlaceholder get() =
        tr("Инструкция для нейросети, например: Напиши напоминание о встрече завтра в 15:00",
            "Instruction for the AI, e.g. Write a reminder about tomorrow's 15:00 meeting")
    val templateIsPrompt get() = tr("Это промпт для AI", "This is an AI prompt")
    val templateIsPromptHint get() = tr(
        "Текст уйдёт на сервер как инструкция, а в поле вставится ответ нейросети.",
        "The text is sent to the server as an instruction and the AI answer is inserted."
    )
    val templateTextHint get() = tr(
        "Готовый текст подставляется сразу, без обращения к серверу.",
        "The ready text is inserted immediately, without a server call."
    )
    val templateBuiltin get() = tr("Встроенный", "Built-in")
    val templateBadgeText get() = tr("текст", "text")
    val templateSaved get() = tr("Шаблон сохранён", "Template saved")
    val templateDeleted get() = tr("Шаблон удалён", "Template deleted")
    val templateLimitReached get() = tr("Можно до ${Templates.MAX_CUSTOM_COUNT} шаблонов", "Up to ${Templates.MAX_CUSTOM_COUNT} templates")
    val templateCommandRequired get() =
        tr("Укажите команду — она начинается с «/»", "Enter a command — it starts with «/»")
    val templateBadCommand get() = tr(
        "Команда: «/», буквы, цифры и «_», до ${Templates.MAX_COMMAND_LENGTH} символов",
        "Command: «/», letters, digits and «_», up to ${Templates.MAX_COMMAND_LENGTH} characters"
    )
    val templateTypeCommand get() = tr(
        "Наберите команду шаблона (например /crypto) и нажмите «Шаблон».",
        "Type a template command (e.g. /crypto) and tap «Template»."
    )
    fun templateNotFound(command: String) = tr(
        "Шаблон $command не найден. Добавьте его: Настройки → Работа с шаблонами.",
        "Template $command not found. Add it: Settings → Templates."
    )
    fun templateApplied(command: String) = tr("Шаблон $command вставлен", "Template $command inserted")
    val templateServiceDown get() = tr(
        "Не удалось получить данные шаблона. Попробуйте позже.",
        "Could not fetch the template data. Try again later."
    )
    fun templateTooLong(limit: Int) = tr(
        "Текст шаблона длиннее $limit символов",
        "Template text is longer than $limit characters"
    )

    val toneBusiness get() = tr("Деловой / Формальный", "Business / Formal")
    val toneFriendly get() = tr("Дружелюбный / Вежливый", "Friendly / Polite")
    val toneShort get() = tr("Краткий / По делу", "Concise / To the point")
    val toneSelling get() = tr("Продающий оффер", "Sales offer")
    val toneBusinessDesc get() =
        tr("💼 Переписать официально для клиентов и руководства", "💼 Rewrite formally for clients and management")
    val toneFriendlyDesc get() =
        tr("🤝 Смягчить формулировки, добавить теплоты", "🤝 Soften the wording, add warmth")
    val toneShortDesc get() =
        tr("⚡ Выжимка сути, убрать лишнюю воду", "⚡ Get to the point, remove fluff")
    val toneSellingDesc get() =
        tr("🔥 Добавить выгоды и призыв к покупке", "🔥 Add benefits and a call to action")

    // ---------- Онбординг ----------
    fun onboardingTitle(step: Int, total: Int) =
        tr("Настройка доступа ($step из $total)", "Access setup ($step of $total)")

    val onboardingMicTitle get() = tr("🎙 Микрофон", "🎙 Microphone")
    val onboardingMicText get() = tr(
        "Нужен для голосовой диктовки (Whisper). Аудио записывается только пока вы держите кнопку «Голос» и отправляется на ваш сервер — нигде не сохраняется.",
        "Used for voice dictation (Whisper). Audio is recorded only while you hold the Voice button and is sent to your server — it is not stored anywhere."
    )
    val onboardingAccTitle get() = tr("♿ Служба доступности (опционально)", "♿ Accessibility service (optional)")
    val onboardingAccText get() = tr(
        "Позволяет читать входящие сообщения в любом мессенджере и предлагать ответы без ручного копирования. Включается отдельно в системных настройках и в любой момент отключается.",
        "Lets the keyboard read incoming messages in any messenger and suggest replies without manual copying. Enabled separately in system settings and can be turned off at any time."
    )
    val allow get() = tr("Разрешить", "Allow")
    val skip get() = tr("Пропустить", "Skip")
    val openSettings get() = tr("Открыть настройки", "Open settings")
    val done get() = tr("Готово", "Done")

    // ---------- Карточка подключения ----------
    val check get() = tr("Проверить", "Check")
    val checking get() = tr("Проверка связи…", "Checking connection…")
    val urlLabel get() = tr("URL API-сервера", "API server URL")
    val urlValid get() = tr("Адрес корректен", "URL is valid")
    val urlInvalid get() =
        tr("Нужен полный URL, например https://aikeybot.ru/api/v1", "Enter a full URL, e.g. https://aikeybot.ru/api/v1")
    val keyLabel get() = tr("API-ключ (X-API-Key)", "API key (X-API-Key)")
    val keyPlaceholder get() =
        tr("Совпадает с SECRET_KEY / MASTER_DEV_KEY на сервере", "Matches SECRET_KEY / MASTER_DEV_KEY on the server")
    val keyValid get() = tr("Ключ заполнен", "Key is filled")
    val keyInvalid get() = tr("Ключ пустой или слишком короткий", "Key is empty or too short")
    val promoLabel get() = tr("Промокод на PRO (30 дней)", "PRO promo code (30 days)")
    val promoActivate get() = tr("Активировать промокод", "Activate promo code")
    val checkAi get() = tr("Проверить AI", "Check AI")
    val aiCheckTimeout get() = tr("AI не ответил за 25 секунд", "AI did not answer within 25 seconds")
    val templateSourceNoCommand get() = tr("В выбранном источнике нет команды шаблона", "No template command in the selected source")
    val checkConnection get() = tr("Проверить связь", "Check connection")
    val serverLabel get() = tr("Сервер", "Server")
    val aiOk get() = tr("AI отвечает", "AI responds")
    val unauthorized get() = tr("Ключ устройства не принят сервером", "The device key was rejected by the server")
    val checkingAi get() = tr("Проверяю…", "Checking…")
    val aiTitle get() = tr("Проверка AI", "AI check")
    val promoTitle get() = tr("Промокод", "Promo code")

    fun serverPlan(tier: String) = tr("Сервер доступен · тариф $tier", "Server available · $tier plan")
    fun promoActivated(until: String) = tr("PRO активирован до $until", "PRO activated until $until")
    fun aiWorksPro(tier: String) = tr("AI работает ✅ (тариф $tier)", "AI works ✅ ($tier plan)")
    fun aiWorksStart(tier: String) = tr(
        "AI работает ✅, но тариф $tier: голос (Whisper) и стилизация недоступны — нужен PRO.",
        "AI works ✅, but the $tier plan: voice (Whisper) and styling are unavailable — PRO required."
    )

    val connInvalidKey get() = tr("Неверный API-ключ", "Invalid API key")
    val connTierDenied get() = tr("Тариф не позволяет", "Plan does not allow it")
    val connNoNetwork get() = tr("Нет связи с сервером", "No connection to the server")
    fun connCode(code: Int) = tr("Сервер вернул код $code", "Server returned code $code")

    val aiInvalidKey get() =
        tr("Неверный API-ключ (X-API-Key). Проверьте ключ в настройках.", "Invalid API key (X-API-Key). Check the key in settings.")
    val aiTierDenied get() = tr("Тариф не позволяет использовать AI. Оформите PRO.", "Your plan does not allow AI. Upgrade to PRO.")
    val aiOffline get() =
        tr("AI недоступна на сервере. Проверьте AI_API_KEY и AI_BASE_URL.", "AI is unavailable on the server. Check AI_API_KEY and AI_BASE_URL.")
    val aiNoNetwork get() = tr("Нет Интернета или сервер недоступен.", "No internet or the server is unreachable.")
    val aiTimeout get() =
        tr("AI не ответила за 15 секунд — попробуйте ещё раз.", "AI did not respond within 15 seconds — try again.")
    val serverRejected get() = tr(
        "Сервер отклонил запрос: текст или стиль слишком длинные либо пустые.",
        "The server rejected the request: the text or style is too long or empty."
    )
    fun textTruncated(limit: Int) = tr(
        "Текст длиннее $limit символов — взяты первые $limit.",
        "The text is longer than $limit characters — the first $limit were used."
    )

    val promoNotFound get() = tr("Промокод не найден.", "Promo code not found.")
    val promoUsed get() = tr("Промокод уже использован.", "Promo code already used.")
    val promoEmpty get() = tr("Пустой промокод.", "Empty promo code.")

    // ---------- Клавиатура ----------

    // ---------- Тосты и ошибки тарифа ----------
    val micGranted get() = tr("Разрешение на микрофон предоставлено 🎙", "Microphone permission granted 🎙")
    val micDenied get() =
        tr("Без доступа к микрофону голосовой ввод Whisper недоступен", "Whisper voice input is unavailable without microphone access")

    fun tierChanged(tier: String) = tr("Тариф на сервере: $tier", "Server plan: $tier")
    val tierError403 get() = tr(
        "Смена тарифа доступна только по MASTER_DEV_KEY. Вставьте его в поле API-ключа.",
        "Plan change is only available with MASTER_DEV_KEY. Put it in the API key field."
    )
    val tierError400 get() = tr("На сервере не задан MASTER_TELEGRAM_ID.", "MASTER_TELEGRAM_ID is not set on the server.")
    val tierError404 get() = tr("Владелец не найден: отправьте /start боту.", "Owner not found: send /start to the bot.")
    val tierError401 get() = tr("Неверный API-ключ.", "Invalid API key.")
    val tierErrorCode get() = tr("Сервер вернул код.", "Server returned a code.")
    val tierNoNetwork get() = tr("Нет связи с сервером.", "No connection to the server.")

    // ---------- Названия языков ----------
    private val EN_LANGUAGE_NAMES = mapOf(
        "ru" to "Russian", "en" to "English", "es" to "Spanish", "de" to "German",
        "fr" to "French", "it" to "Italian", "pt" to "Portuguese", "tr" to "Turkish",
        "pl" to "Polish", "uk" to "Ukrainian", "be" to "Belarusian", "kk" to "Kazakh",
        "uz" to "Uzbek", "ky" to "Kyrgyz", "tg" to "Tajik", "tk" to "Turkmen",
        "az" to "Azerbaijani", "hy" to "Armenian", "ka" to "Georgian", "ro" to "Romanian",
        "lv" to "Latvian", "lt" to "Lithuanian", "et" to "Estonian", "tt" to "Tatar",
        "zh" to "Chinese", "ja" to "Japanese", "ko" to "Korean", "ar" to "Arabic",
        "hi" to "Hindi", "he" to "Hebrew"
    )

    fun languageName(code: String, fallback: String): String =
        if (Locale.getDefault().language.equals("en", ignoreCase = true)) {
            EN_LANGUAGE_NAMES[code] ?: fallback
        } else {
            fallback
        }

    // ---------- Тосты клавиатуры ----------
    val selectSource get() = tr("Выберите источник в нижней ленте", "Select a source in the bottom strip")
    val fixDone get() = tr("Орфография исправлена ✨", "Spelling fixed ✨")
    fun error(message: String?) = tr("Ошибка: $message", "Error: $message")
    val recordingStarted get() = tr("🎙 Запись началась... Говорите", "🎙 Recording started… Speak")
    val recordingFailed get() = tr(
        "Не удалось запустить запись аудио. Проверьте разрешение на микрофон в настройках.",
        "Could not start audio recording. Check microphone permission in settings."
    )
    fun recognitionError(message: String?) = tr("Ошибка распознавания: $message", "Recognition error: $message")
    val recordingTooShort get() = tr("Аудиозапись слишком короткая", "Recording is too short")
    fun toneChanged(tone: String) = tr("Тон изменён: $tone", "Tone changed: $tone")
    fun styleError(message: String?) = tr("Ошибка стилизации: $message", "Styling error: $message")
    fun translatedTo(lang: String) = tr("Переведено на $lang", "Translated to $lang")
    fun translateError(message: String?) = tr("Ошибка перевода: $message", "Translation error: $message")
    val browserError get() = tr("Не удалось открыть браузер", "Could not open the browser")
    val placeNotFound get() = tr("Место не найдено", "Place not found")
    fun searchError(message: String?) = tr("Ошибка поиска: $message", "Search error: $message")
    val aiNoVariants get() = tr("AI не предложил вариантов", "AI returned no options")
    fun aiError(message: String?) = tr("Не удалось получить ответы AI: $message", "Could not get AI replies: $message")
    val accessibilityDisabled get() = tr(
        "Служба доступности AiKeyBot выключена — включите её в Настройки → Спец. возможности",
        "AiKeyBot accessibility service is off — enable it in Settings → Accessibility"
    )
}
