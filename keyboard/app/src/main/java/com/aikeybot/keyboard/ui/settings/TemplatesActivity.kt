package com.aikeybot.keyboard.ui.settings

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.MessageTemplate
import com.aikeybot.keyboard.network.ApiClient
import com.aikeybot.keyboard.network.ApiException
import com.aikeybot.keyboard.network.KeyboardTemplateItem
import kotlinx.coroutines.launch
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.data.Templates
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

/**
 * «Работа с шаблонами»: список, добавление, изменение и удаление шаблонов.
 *
 * Шаблон — это команда (`/crypto`, `/hello`), которую пользователь набирает в любом
 * чате и заменяет кнопкой «Шаблон» в ленте клавиатуры. Шаблон либо подставляет
 * готовый текст (локально, без сети), либо отправляет промпт на сервер и вставляет
 * ответ нейросети. Встроенный `/crypto` считает сервер — его нельзя изменить.
 *
 * Текст правится локально и сохраняется только по завершении ввода: во время набора
 * ничего не пишется и никуда не отправляется.
 */
class TemplatesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val settingsManager = SettingsManager(this)
        setContent {
            val isDark = settingsManager.isDarkTheme(isSystemInDarkTheme())
            ApplySystemBars(isDark)
            MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
                TemplatesScreen(settingsManager, isDark)
            }
        }
    }
}

/** null — список; -1 — новый шаблон; >= 0 — редактирование своего шаблона. */
private const val NEW_TEMPLATE_INDEX = -1

@Composable
private fun TemplatesScreen(settingsManager: SettingsManager, isDark: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var custom by remember { mutableStateOf(settingsManager.templates()) }
    var editorIndex by remember { mutableStateOf<Int?>(null) }
    var pendingDeleteIndex by remember { mutableStateOf<Int?>(null) }
    var linked by remember { mutableStateOf(settingsManager.botLinked) }
    var linkCode by remember { mutableStateOf("") }
    var linking by remember { mutableStateOf(false) }

    /** Отдаёт шаблоны боту сразу после сохранения — не ждём суточной синхронизации. */
    fun pushTemplatesNow() {
        ApiClient.baseUrl = settingsManager.serverUrl
        ApiClient.apiKey = settingsManager.apiKey
        ApiClient.deviceId = settingsManager.deviceId
        settingsManager.lastTemplateSyncAt = System.currentTimeMillis()
        val payload = custom.map {
            KeyboardTemplateItem(command = it.command, text = it.text, is_prompt = it.isPrompt)
        }
        scope.launch { ApiClient.syncTemplates(payload) }
    }

    fun commit(index: Int, command: String, text: String, isPrompt: Boolean) {
        val updated = Templates.upsert(custom, index, command, text, isPrompt)
        if (updated != custom) {
            settingsManager.saveTemplates(updated)
            custom = updated
            // Честно сообщаем, если текст пришлось обрезать: молча терять хвост плохо.
            if (Templates.isTextTooLong(text)) {
                Toast.makeText(
                    context,
                    UiStrings.templateTruncated(Templates.MAX_TEXT_LENGTH),
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(context, UiStrings.templateSaved, Toast.LENGTH_SHORT).show()
            }
            pushTemplatesNow()
        }
        editorIndex = null
    }

    fun delete(index: Int) {
        val updated = Templates.remove(custom, index)
        if (updated != custom) {
            settingsManager.saveTemplates(updated)
            custom = updated
            Toast.makeText(context, UiStrings.templateDeleted, Toast.LENGTH_SHORT).show()
            pushTemplatesNow()
        }
        pendingDeleteIndex = null
        editorIndex = null
    }

    fun link() {
        val code = linkCode.trim()
        if (code.isEmpty() || linking) return
        linking = true
        ApiClient.baseUrl = settingsManager.serverUrl
        ApiClient.apiKey = settingsManager.apiKey
        ApiClient.deviceId = settingsManager.deviceId
        scope.launch {
            val result = ApiClient.linkDevice(code)
            linking = false
            result.onSuccess { response ->
                if (response.linked) {
                    settingsManager.botLinked = true
                    linked = true
                    linkCode = ""
                    Toast.makeText(context, UiStrings.botLinkOk, Toast.LENGTH_SHORT).show()
                    pushTemplatesNow()
                }
            }.onFailure { error ->
                Toast.makeText(context, describeLinkError(error), Toast.LENGTH_LONG).show()
            }
        }
    }

    val editing = editorIndex
    if (editing == null) {
        TemplatesListContent(
            custom = custom,
            isDark = isDark,
            onAdd = { editorIndex = NEW_TEMPLATE_INDEX },
            onEdit = { index -> editorIndex = index },
            onClose = { (context as? Activity)?.finish() },
            linked = linked,
            linkCode = linkCode,
            linking = linking,
            settingsManager = settingsManager,
            onLinkCodeChange = { linkCode = it },
            onLink = { link() }
        )
    } else {
        val current = custom.getOrNull(editing)
        TemplateEditorContent(
            initialCommand = current?.command.orEmpty(),
            initialText = current?.text.orEmpty(),
            initialIsPrompt = current?.isPrompt ?: false,
            canDelete = current != null,
            isDark = isDark,
            onSave = { command, text, isPrompt -> commit(editing, command, text, isPrompt) },
            onDelete = { pendingDeleteIndex = editing },
            onCancel = { editorIndex = null }
        )
    }

    val deletingIndex = pendingDeleteIndex
    if (deletingIndex != null) {
        val template = custom.getOrNull(deletingIndex)
        AlertDialog(
            onDismissRequest = { pendingDeleteIndex = null },
            title = { Text(UiStrings.confirmDeleteTitle) },
            text = { Text(template?.command.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { delete(deletingIndex) }) {
                    Text(UiStrings.yesDelete, color = RecordingRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteIndex = null }) { Text(UiStrings.cancel) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplatesListContent(
    custom: List<MessageTemplate>,
    isDark: Boolean,
    onAdd: () -> Unit,
    onEdit: (Int) -> Unit,
    onClose: () -> Unit,
    linked: Boolean,
    linkCode: String,
    linking: Boolean,
    settingsManager: SettingsManager,
    onLinkCodeChange: (String) -> Unit,
    onLink: () -> Unit
) {
    val bg = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val canAdd = custom.size < Templates.MAX_CUSTOM_COUNT
    val builtin = Templates.builtin()

    Scaffold(
        containerColor = bg,
        topBar = {
            TopAppBar(
                title = { Text(UiStrings.templatesTitle, fontWeight = FontWeight.Bold, color = textColor) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = UiStrings.back, tint = textColor)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bg)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            CollapsibleSection(
                id = "templates_bot",
                title = UiStrings.botLinkTitle,
                summary = if (linked) UiStrings.botLinkLinked else UiStrings.botLinkNotLinked,
                settingsManager = settingsManager,
                isDark = isDark
            ) {
                BotLinkCard(
                    linked = linked,
                    code = linkCode,
                    linking = linking,
                    onCodeChange = onLinkCodeChange,
                    onLink = onLink,
                    isDark = isDark
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(UiStrings.templatesHint, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(builtin) { _, template ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = template.command,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = textColor,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(UiStrings.templateBuiltin, fontSize = 11.sp, color = AiAccent)
                            }
                            Text(
                                text = template.text,
                                fontSize = 12.sp,
                                color = textColor.copy(alpha = 0.6f),
                                maxLines = 2
                            )
                        }
                    }
                }

                itemsIndexed(custom) { index, template ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEdit(index) },
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = template.command,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = textColor,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (template.isPrompt) "AI" else UiStrings.templateBadgeText,
                                    fontSize = 11.sp,
                                    color = if (template.isPrompt) AiAccent else SuccessGreen
                                )
                            }
                            Text(
                                text = template.text,
                                fontSize = 12.sp,
                                color = textColor.copy(alpha = 0.6f),
                                maxLines = 2
                            )
                        }
                    }
                }

                if (custom.isEmpty()) {
                    item {
                        Text(UiStrings.templatesEmpty, fontSize = 13.sp, color = textColor.copy(alpha = 0.5f))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onAdd, enabled = canAdd, modifier = Modifier.fillMaxWidth()) {
                Text(UiStrings.templateAdd)
            }
            if (!canAdd) {
                Text(UiStrings.templateLimitReached, fontSize = 12.sp, color = textColor.copy(alpha = 0.6f))
            }
        }
    }
}

/**
 * Карточка связи клавиатуры с ботом: статус, поле кода и кнопка.
 *
 * Код выдаёт бот в личном чате (меню «🔗 Связать клавиатуру»), он одноразовый
 * и живёт 15 минут. После привязки шаблоны этого устройства уходят владельцу,
 * и автоответчик может использовать их в ответах ИИ.
 */
@Composable
private fun BotLinkCard(
    linked: Boolean,
    code: String,
    linking: Boolean,
    onCodeChange: (String) -> Unit,
    onLink: () -> Unit,
    isDark: Boolean
) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(UiStrings.botLinkTitle, fontSize = 14.sp, color = textColor, modifier = Modifier.weight(1f))
                Text(
                    text = if (linked) UiStrings.botLinkLinked else UiStrings.botLinkNotLinked,
                    fontSize = 12.sp,
                    color = if (linked) SuccessGreen else RecordingRed
                )
            }
            Text(UiStrings.botLinkHint, fontSize = 11.sp, color = textColor.copy(alpha = 0.6f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = code,
                    onValueChange = onCodeChange,
                    label = { Text(UiStrings.botLinkCodeLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onLink() })
                )
                Button(onClick = onLink, enabled = code.isNotBlank() && !linking) {
                    Text(UiStrings.botLinkButton, fontSize = 12.sp)
                }
            }
        }
    }
}

/** Тексты ошибок привязки по коду ответа сервера. */
private fun describeLinkError(error: Throwable): String = when {
    error is ApiException && error.code == 404 -> UiStrings.botLinkNotFound
    error is ApiException && error.code == 409 -> UiStrings.botLinkUsed
    error is ApiException && error.code == 410 -> UiStrings.botLinkExpired
    error is ApiException -> UiStrings.connCode(error.code)
    else -> UiStrings.connNoNetwork
}

/**
 * Счётчик символов под полем текста/промпта.
 *
 * Читает [TemplateDraft.text] внутри себя, поэтому набор перерисовывает только
 * эту строку. Краснеет, когда текст длиннее лимита: при сохранении он обрежется.
 */
@Composable
private fun TemplateCharCounter(draft: TemplateDraft, textColor: Color) {
    val used = draft.text.trim().length
    val overLimit = used > Templates.MAX_TEXT_LENGTH
    Text(
        text = UiStrings.templateCharsUsed(used, Templates.MAX_TEXT_LENGTH),
        fontSize = 10.sp,
        color = if (overLimit) RecordingRed else textColor.copy(alpha = 0.55f),
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Черновик шаблона: читается только своим полем, чтобы набор не перерисовывал список. */
@Stable
private class TemplateDraft(initialCommand: String, initialText: String, initialIsPrompt: Boolean) {
    var command by mutableStateOf(initialCommand)
    var text by mutableStateOf(initialText)
    var isPrompt by mutableStateOf(initialIsPrompt)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateEditorContent(
    initialCommand: String,
    initialText: String,
    initialIsPrompt: Boolean,
    canDelete: Boolean,
    isDark: Boolean,
    onSave: (String, String, Boolean) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit
) {
    val bg = if (isDark) DarkBackground else LightBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val focusManager = LocalFocusManager.current
    val draft = remember { TemplateDraft(initialCommand, initialText, initialIsPrompt) }

    val commandValid = Templates.normalizeCommand(draft.command) != null
    val canSave = commandValid && draft.text.isNotBlank()

    val finish: () -> Unit = {
        if (canSave) onSave(draft.command, draft.text, draft.isPrompt) else onCancel()
    }
    BackHandler { finish() }

    Scaffold(
        containerColor = bg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (canDelete) UiStrings.templateEditTitle else UiStrings.templateNewTitle,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                },
                navigationIcon = {
                    IconButton(onClick = finish) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = UiStrings.back, tint = textColor)
                    }
                },
                actions = {
                    TextButton(onClick = finish, enabled = canSave) {
                        Text(UiStrings.save, fontWeight = FontWeight.SemiBold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bg)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = draft.command,
                onValueChange = { draft.command = it },
                label = { Text(UiStrings.templateCommandLabel) },
                placeholder = { Text(UiStrings.templateCommandPlaceholder) },
                singleLine = true,
                isError = draft.command.isNotBlank() && !commandValid,
                supportingText = if (draft.command.isNotBlank() && !commandValid) {
                    { Text(UiStrings.templateBadCommand) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(UiStrings.templateIsPrompt, fontSize = 14.sp, color = textColor)
                }
                Switch(
                    checked = draft.isPrompt,
                    onCheckedChange = { draft.isPrompt = it }
                )
            }
            Text(
                text = if (draft.isPrompt) UiStrings.templateIsPromptHint else UiStrings.templateTextHint,
                fontSize = 11.sp,
                color = textColor.copy(alpha = 0.6f)
            )

            OutlinedTextField(
                value = draft.text,
                onValueChange = { draft.text = it },
                label = {
                    Text(if (draft.isPrompt) UiStrings.templatePromptLabel else UiStrings.templateTextLabel)
                },
                placeholder = {
                    Text(
                        if (draft.isPrompt) UiStrings.templatePromptPlaceholder
                        else UiStrings.templateTextPlaceholder
                    )
                },
                minLines = 3,
                maxLines = Int.MAX_VALUE,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 240.dp)
            )

            // Счётчик — отдельным композаблом: он читает draft.text, поэтому
            // перерисовывается только он, а не весь экран на каждую букву.
            TemplateCharCounter(draft = draft, textColor = textColor)

            Button(onClick = finish, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
                Text(UiStrings.save)
            }

            if (canDelete) {
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text(UiStrings.deleteStyle, color = RecordingRed)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
