package com.aikeybot.keyboard.data

/**
 * Шаблон быстрой вставки.
 *
 * Пользователь набирает команду (например `/crypto`) в любом чате, не отправляя её,
 * и нажимает «Шаблон»: клавиатура заменяет команду результатом.
 *
 * @param command   команда в виде `/слово`
 * @param text      готовый текст на замену либо инструкция для нейросети
 * @param isPrompt  true — [text] это промпт: ответ генерирует сервер;
 *                  false — готовый текст, подставляется локально
 * @param isBuiltin true — значение считает сервер (например, `/crypto`); такой шаблон
 *                  нельзя изменить или удалить
 */
data class MessageTemplate(
    val command: String,
    val text: String = "",
    val isPrompt: Boolean = false,
    val isBuiltin: Boolean = false
)

/**
 * Чистые правила работы с шаблонами: нормализация, лимиты, поиск и разбор команды
 * из текста перед курсором. Не зависит от Android — покрыто unit-тестами.
 */
object Templates {

    const val MAX_CUSTOM_COUNT = 20
    const val MAX_COMMAND_LENGTH = 32
    const val MAX_TEXT_LENGTH = 4000

    /** Встроенная команда: курсы криптовалют, считается на сервере без токенов LLM. */
    const val CRYPTO_COMMAND = "/crypto"

    /** Максимальная длина аргумента команды (/ip 8.8.8.8, /country Япония). */
    const val MAX_ARGUMENT_LENGTH = 80

    /** Встроенные шаблоны, которые всегда есть в списке (только чтение). */
    fun builtin(): List<MessageTemplate> = listOf(
        builtinTemplate(CRYPTO_COMMAND, "Курсы криптовалют за 24 часа (USD)"),
        builtinTemplate("/fiat", "Курсы ЦБ РФ и изменение за день"),
        builtinTemplate("/ip", "Справка по IP-адресу: /ip 8.8.8.8"),
        builtinTemplate("/launch", "Ближайшие запуски ракет и их статус"),
        builtinTemplate("/orbit", "Кто сейчас на орбите и где МКС"),
        builtinTemplate("/quake", "Землетрясения за сутки (магнитуда ≥ 4.5)"),
        builtinTemplate("/games", "Бесплатные раздачи игр в Steam, Epic и GOG"),
        builtinTemplate("/history", "Этот день в истории — на русском"),
        builtinTemplate("/tech", "Топ новостей Hacker News"),
        builtinTemplate("/recipe", "Случайный рецепт с ингредиентами"),
        builtinTemplate("/cocktail", "Случайный коктейль с рецептом"),
        builtinTemplate("/country", "Досье на страну: /country Япония"),
        builtinTemplate("/holiday", "Ближайшие праздники в мире")
    )

    private fun builtinTemplate(command: String, text: String) =
        MessageTemplate(command = command, text = text, isPrompt = false, isBuiltin = true)

    /** Команды встроенных шаблонов — их нельзя занять своим шаблоном. */
    fun builtinCommands(): Set<String> = builtin().map { it.command }.toSet()

    /**
     * Приводит ввод к виду `/команда` или возвращает null.
     * Допустимы буквы (латиница и кириллица), цифры и «_», до [MAX_COMMAND_LENGTH].
     */
    fun normalizeCommand(raw: String): String? {
        val candidate = raw.trim().lowercase()
        if (!candidate.startsWith("/")) return null
        val head = candidate.split(Regex("\\s+"), limit = 2).first().substringBefore("@")
        if (head.length < 2 || head.length > MAX_COMMAND_LENGTH) return null
        if (!head.drop(1).all { it.isLetterOrDigit() || it == '_' }) return null
        return head
    }

    fun normalizeText(raw: String): String = raw.trim().take(MAX_TEXT_LENGTH)

    /** Текст не помещается в лимит и будет обрезан при сохранении. */
    fun isTextTooLong(raw: String): Boolean = raw.trim().length > MAX_TEXT_LENGTH

    /** Встроенные шаблоны первыми, затем свои (без дублей и без пустых). */
    fun all(custom: List<MessageTemplate>): List<MessageTemplate> =
        builtin() + sanitize(custom)

    /** Чистит список своих шаблонов: команды в нижнем регистре, без пустых и дублей. */
    fun sanitize(custom: List<MessageTemplate>): List<MessageTemplate> = custom
        .mapNotNull { template ->
            val command = normalizeCommand(template.command) ?: return@mapNotNull null
            if (command in builtinCommands()) return@mapNotNull null // встроенная команда
            val text = normalizeText(template.text)
            if (text.isEmpty()) return@mapNotNull null
            MessageTemplate(command = command, text = text, isPrompt = template.isPrompt, isBuiltin = false)
        }
        .distinctBy { it.command }
        .take(MAX_CUSTOM_COUNT)

    /**
     * Добавляет или изменяет свой шаблон.
     * [index] вне диапазона — добавление в конец; пустой текст удаляет шаблон.
     */
    fun upsert(
        custom: List<MessageTemplate>,
        index: Int,
        command: String,
        text: String,
        isPrompt: Boolean
    ): List<MessageTemplate> {
        val list = sanitize(custom).toMutableList()
        val normalizedCommand = normalizeCommand(command)
        val normalizedText = normalizeText(text)

        if (normalizedCommand == null || normalizedText.isEmpty()) {
            if (index in list.indices && normalizedText.isEmpty()) list.removeAt(index)
            return list
        }

        val updated = MessageTemplate(
            command = normalizedCommand,
            text = normalizedText,
            isPrompt = isPrompt,
            isBuiltin = false
        )

        // Редактируемая запись заменяется, а не добавляется рядом: убираем её саму
        // и чужие шаблоны с той же командой (переименование в существующую команду).
        val editing = index in list.indices
        val kept = list.filterIndexed { position, template ->
            position != index && template.command != normalizedCommand
        }.toMutableList()

        // Вставляем на прежнее место (с поправкой на удалённые дубли) или в конец.
        val insertAt = if (editing) {
            list.take(index).count { it.command != normalizedCommand }
        } else {
            kept.size
        }
        kept.add(insertAt.coerceAtMost(kept.size), updated)
        return sanitize(kept)
    }

    /** Удаляет свой шаблон по позиции; неверный индекс игнорируется. */
    fun remove(custom: List<MessageTemplate>, index: Int): List<MessageTemplate> {
        val list = sanitize(custom)
        if (index !in list.indices) return list
        return list.filterIndexed { position, _ -> position != index }
    }

    /** Ищет шаблон по команде (регистр и @bot не важны). */
    fun find(custom: List<MessageTemplate>, command: String): MessageTemplate? {
        val normalized = normalizeCommand(command) ?: return null
        return all(custom).firstOrNull { it.command == normalized }
    }

    /**
     * Набранная команда из текста перед курсором.
     *
     * @param typedLength сколько символов перед курсором занимает команда
     *                    (вместе с пробелами после неё) — их и нужно заменить.
     */
    data class CommandMatch(
        val command: String,
        val typedLength: Int,
        val argument: String = "",
    )

    /**
     * Команда шаблона, найденная в произвольном тексте (например, в выбранном источнике).
     *
     * Возвращает последнюю известную команду: в сообщении их может быть несколько,
     * и последняя — та, которую пользователь цитирует.
     */
    fun commandIn(custom: List<MessageTemplate>, text: String): CommandMatch? {
        if (text.isBlank()) return null
        val known = all(custom).map { it.command }.toSet()
        val match = Regex("/[\\p{L}\\p{N}_]+") // буквы любых алфавитов: /цена, /weather
            .findAll(text)
            .lastOrNull { normalizeCommand(it.value) in known } ?: return null
        val command = normalizeCommand(match.value) ?: return null
        val argument = text.substring(match.range.last + 1)
            .lineSequence().first().trim()
            .take(MAX_ARGUMENT_LENGTH)
        return CommandMatch(command, typedLength = 0, argument = argument)
    }

    fun extractCommand(textBeforeCursor: String): CommandMatch? {
        if (textBeforeCursor.isBlank()) return null

        // 1. Последний токен — команда без аргумента (обычный случай).
        Regex("(\\S+)\\s*$").find(textBeforeCursor)?.let { match ->
            normalizeCommand(match.groupValues[1])?.let { command ->
                return CommandMatch(command, textBeforeCursor.length - match.range.first)
            }
        }

        // 2. Команда с аргументом: /ip 8.8.8.8, /country Япония.
        val regex = Regex("/([\\p{L}\\p{N}_]{1,31})(?=\\s)") // кириллица тоже: /погода Москва
        for (match in regex.findAll(textBeforeCursor).toList().asReversed()) {
            val command = normalizeCommand(match.value) ?: continue
            val argument = textBeforeCursor.substring(match.range.last + 1).trim()
            if (argument.isEmpty() || argument.length > MAX_ARGUMENT_LENGTH) continue
            return CommandMatch(
                command = command,
                typedLength = textBeforeCursor.length - match.range.first,
                argument = argument,
            )
        }
        return null
    }
}
