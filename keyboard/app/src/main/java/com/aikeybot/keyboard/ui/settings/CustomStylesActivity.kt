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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.CustomStyle
import com.aikeybot.keyboard.data.CustomStyles
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

/** Позиция «создать новый стиль» в состоянии редактора. */
private const val NEW_STYLE_INDEX = -1

/**
 * Экран пользовательских стилей (до 10): список + редактор на этом же экране.
 *
 * Почему редактор не в диалоге: диалог — отдельное окно поверх клавиатуры, и при
 * вводе система двигает и сжимает его на каждое нажатие. Форма на самом экране
 * получает `adjustResize` (см. манифест) и [Modifier.imePadding] — клавиатура
 * аккуратно сжимает окно, ввод не дёргается.
 *
 * Главное правило: пока пользователь печатает, текст живёт только в локальном
 * состоянии Compose. В настройки он попадает ровно в момент завершения ввода —
 * по кнопке «Сохранить», стрелке «Назад», системной кнопке «Назад» или «Готово»
 * на клавиатуре. Никаких сетевых запросов из этой формы нет вообще.
 */
class CustomStylesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Клавиатура сжимает окно, а не наезжает на поля ввода.
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val settingsManager = SettingsManager(this)
        setContent {
            val isDark = settingsManager.isDarkTheme(isSystemInDarkTheme())
            ApplySystemBars(isDark)
            MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
                CustomStylesScreen(settingsManager, isDark)
            }
        }
    }
}

@Composable
private fun CustomStylesScreen(settingsManager: SettingsManager, isDark: Boolean) {
    val context = LocalContext.current
    var styles by remember { mutableStateOf(settingsManager.customStyles()) }
    // null — список; -1 — новый стиль; >= 0 — редактирование по индексу.
    var editorIndex by remember { mutableStateOf<Int?>(null) }
    var pendingDeleteIndex by remember { mutableStateOf<Int?>(null) }

    // Единственное место, где набранный текст попадает в настройки.
    // Вызывается только по завершении редактирования (кнопка/назад/«Готово»).
    fun commitStyle(index: Int, title: String, prompt: String) {
        val updated = CustomStyles.upsert(styles, index, title, prompt)
        if (updated != styles) {
            settingsManager.saveCustomStyles(updated)
            styles = updated
            Toast.makeText(context, UiStrings.styleSaved, Toast.LENGTH_SHORT).show()
        }
        editorIndex = null
    }

    fun deleteStyle(index: Int) {
        val updated = CustomStyles.remove(styles, index)
        if (updated != styles) {
            settingsManager.saveCustomStyles(updated)
            styles = updated
            Toast.makeText(context, UiStrings.styleDeleted, Toast.LENGTH_SHORT).show()
        }
        pendingDeleteIndex = null
        editorIndex = null
    }

    val editing = editorIndex
    if (editing == null) {
        StylesListContent(
            styles = styles,
            isDark = isDark,
            onAdd = { editorIndex = NEW_STYLE_INDEX },
            onEdit = { index -> editorIndex = index },
            onClose = { (context as? Activity)?.finish() }
        )
    } else {
        val current = styles.getOrNull(editing)
        StyleEditorContent(
            initialTitle = current?.title.orEmpty(),
            initialPrompt = current?.prompt.orEmpty(),
            canDelete = current != null,
            isDark = isDark,
            onSave = { title, prompt -> commitStyle(editing, title, prompt) },
            onDelete = { pendingDeleteIndex = editing },
            onCancel = { editorIndex = null }
        )
    }

    val deletingIndex = pendingDeleteIndex
    if (deletingIndex != null) {
        val style = styles.getOrNull(deletingIndex)
        AlertDialog(
            onDismissRequest = { pendingDeleteIndex = null },
            title = { Text(UiStrings.confirmDeleteTitle) },
            text = { Text(UiStrings.confirmDeleteStyle(style?.title.orEmpty())) },
            confirmButton = {
                TextButton(onClick = { deleteStyle(deletingIndex) }) {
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
private fun StylesListContent(
    styles: List<CustomStyle>,
    isDark: Boolean,
    onAdd: () -> Unit,
    onEdit: (Int) -> Unit,
    onClose: () -> Unit
) {
    val bg = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val canAdd = styles.size < CustomStyles.MAX_COUNT

    Scaffold(
        containerColor = bg,
        topBar = {
            TopAppBar(
                title = { Text(UiStrings.myStyles, fontWeight = FontWeight.Bold, color = textColor) },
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
            if (styles.isEmpty()) {
                Text(UiStrings.noStyles, fontSize = 14.sp, color = textColor.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // itemsIndexed, а не items + indexOf: одинаковые стили не должны
                    // открывать не тот элемент.
                    itemsIndexed(styles) { index, style ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEdit(index) },
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = style.title.ifBlank { UiStrings.customStyleTitlePlaceholder },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = textColor
                                )
                                if (style.prompt.isNotBlank()) {
                                    Text(
                                        text = style.prompt,
                                        fontSize = 12.sp,
                                        color = textColor.copy(alpha = 0.6f),
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onAdd, enabled = canAdd, modifier = Modifier.fillMaxWidth()) {
                Text(UiStrings.addStyle)
            }
            if (!canAdd) {
                Text(
                    UiStrings.styleLimitReached,
                    fontSize = 12.sp,
                    color = textColor.copy(alpha = 0.6f)
                )
            }
        }
    }
}

/**
 * Черновик стиля. Название и промпт читаются **каждым полем по отдельности**, а не
 * родителем: нажатие в промпте больше не перестраивает название, кнопки и подсказки.
 *
 * Раньше `StyleEditorContent` читал оба поля в своём теле, поэтому на каждый символ
 * пересобирался весь экран целиком — обе многострочные раскладки текста, декорации
 * полей и кнопки. Отсюда и симптом «чем длиннее промпт, тем сильнее тормозит»:
 * стоимость нажатия росла вместе с длиной текста.
 */
@Stable
private class StyleDraft(initialTitle: String, initialPrompt: String) {
    var title by mutableStateOf(initialTitle)
    var prompt by mutableStateOf(initialPrompt)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StyleEditorContent(
    initialTitle: String,
    initialPrompt: String,
    canDelete: Boolean,
    isDark: Boolean,
    onSave: (String, String) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit
) {
    val bg = if (isDark) DarkBackground else LightBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val draft = remember { StyleDraft(initialTitle, initialPrompt) }

    // «Назад» сохраняет набранное, но только если стиль можно выбрать (есть название).
    val finish: () -> Unit = {
        if (draft.title.isNotBlank()) onSave(draft.title, draft.prompt) else onCancel()
    }
    BackHandler { finish() }

    Scaffold(
        containerColor = bg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (canDelete) UiStrings.editStyle else UiStrings.newStyle,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                },
                navigationIcon = {
                    IconButton(onClick = finish) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = UiStrings.back, tint = textColor)
                    }
                },
                actions = { SaveAction(draft = draft, onFinish = finish) },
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
            StyleTitleField(draft = draft)
            StylePromptField(draft = draft, onDone = finish)
            SaveRow(draft = draft, onSave = onSave)
            if (canDelete) {
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text(UiStrings.deleteStyle, color = RecordingRed)
                }
            }
            Text(
                UiStrings.styleSaveHint,
                fontSize = 11.sp,
                color = textColor.copy(alpha = 0.55f)
            )
            // Запас под клавиатуру: последнее поле и кнопки остаются видимыми.
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/** «Сохранить» в шапке: читает только название, поэтому промпт его не перерисовывает. */
@Composable
private fun SaveAction(draft: StyleDraft, onFinish: () -> Unit) {
    TextButton(onClick = onFinish, enabled = draft.title.isNotBlank()) {
        Text(UiStrings.save, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StyleTitleField(draft: StyleDraft) {
    val focusManager = LocalFocusManager.current
    val tooLong = lengthLimitExceeded(draft.title)

    OutlinedTextField(
        value = draft.title,
        // Только локальное состояние: ни сохранений, ни запросов на нажатие.
        onValueChange = { draft.title = it },
        label = { Text(UiStrings.customStyleTitleLabel) },
        placeholder = { Text(UiStrings.customStyleTitlePlaceholder) },
        singleLine = true,
        isError = tooLong,
        supportingText = {
            Text(
                when {
                    draft.title.isBlank() -> UiStrings.styleTitleRequired
                    tooLong -> UiStrings.styleTitleTooLong
                    else -> UiStrings.styleTitleLimit
                }
            )
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun StylePromptField(draft: StyleDraft, onDone: () -> Unit) {
    val tooLong = lengthLimitExceeded(draft.prompt, CustomStyles.MAX_PROMPT_LENGTH)

    OutlinedTextField(
        value = draft.prompt,
        onValueChange = { draft.prompt = it },
        label = { Text(UiStrings.customPromptLabel) },
        placeholder = { Text(UiStrings.customPromptPlaceholder) },
        // Высота ограничена: длинный промпт прокручивается внутри поля и не
        // заставляет пересобирать раскладку экрана на каждой новой строке.
        minLines = 3,
        maxLines = Int.MAX_VALUE,
        isError = tooLong,
        supportingText = {
            Text(if (tooLong) UiStrings.stylePromptTooLong else UiStrings.stylePromptLimit)
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = 220.dp)
    )
}

@Composable
private fun SaveRow(draft: StyleDraft, onSave: (String, String) -> Unit) {
    Button(
        onClick = { onSave(draft.title, draft.prompt) },
        enabled = draft.title.isNotBlank(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(UiStrings.save)
    }
}

/** Проверка лимита без сохранения: подсказываем, но не блокируем ввод. */
private fun lengthLimitExceeded(value: String, limit: Int = CustomStyles.MAX_TITLE_LENGTH): Boolean =
    value.trim().length > limit
