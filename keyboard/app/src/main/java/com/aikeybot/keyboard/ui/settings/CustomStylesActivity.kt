package com.aikeybot.keyboard.ui.settings

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.CustomStyle
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

/** Отдельный экран редактирования пользовательских стилей (до 10). */
class CustomStylesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsManager = SettingsManager(this)
        setContent {
            val isDark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
                CustomStylesScreen(settingsManager, isDark)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomStylesScreen(settingsManager: SettingsManager, isDark: Boolean) {
    val context = LocalContext.current
    val bg = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText

    var styles by remember { mutableStateOf(settingsManager.customStyles()) }
    var editorOpen by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf(-1) }

    Scaffold(
        containerColor = bg,
        topBar = {
            TopAppBar(
                title = { Text(UiStrings.myStyles, fontWeight = FontWeight.Bold, color = textColor) },
                navigationIcon = {
                    IconButton(onClick = { (context as? Activity)?.finish() }) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = UiStrings.back,
                            tint = textColor
                        )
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
                Text(
                    UiStrings.noStyles,
                    fontSize = 14.sp,
                    color = textColor.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(styles) { style ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editingIndex = styles.indexOf(style)
                                    editorOpen = true
                                },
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
            Button(
                onClick = {
                    editingIndex = -1
                    editorOpen = true
                },
                enabled = styles.size < SettingsManager.MAX_CUSTOM_STYLES,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(UiStrings.addStyle)
            }
            if (styles.size >= SettingsManager.MAX_CUSTOM_STYLES) {
                Text(
                    UiStrings.styleLimitReached,
                    fontSize = 12.sp,
                    color = textColor.copy(alpha = 0.6f)
                )
            }
        }
    }

    if (editorOpen) {
        val current = styles.getOrNull(editingIndex)
        StyleEditorDialog(
            initialTitle = current?.title ?: "",
            initialPrompt = current?.prompt ?: "",
            canDelete = editingIndex in styles.indices,
            onSave = { title, prompt ->
                val list = settingsManager.customStyles().toMutableList()
                val updated = CustomStyle(title.trim(), prompt)
                if (editingIndex in list.indices) {
                    list[editingIndex] = updated
                } else {
                    list.add(updated)
                }
                settingsManager.saveCustomStyles(list.take(SettingsManager.MAX_CUSTOM_STYLES))
                styles = settingsManager.customStyles()
                editorOpen = false
            },
            onDelete = {
                if (editingIndex in styles.indices) {
                    val list = settingsManager.customStyles().toMutableList()
                    list.removeAt(editingIndex)
                    settingsManager.saveCustomStyles(list)
                    styles = settingsManager.customStyles()
                }
                editorOpen = false
            },
            onDismiss = { editorOpen = false }
        )
    }
}

@Composable
private fun StyleEditorDialog(
    initialTitle: String,
    initialPrompt: String,
    canDelete: Boolean,
    onSave: (String, String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var prompt by remember { mutableStateOf(initialPrompt) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(UiStrings.customStyleTitleLabel) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 40) title = it },
                    label = { Text(UiStrings.customStyleTitleLabel) },
                    placeholder = { Text(UiStrings.customStyleTitlePlaceholder) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { if (it.length <= 500) prompt = it },
                    label = { Text(UiStrings.customPromptLabel) },
                    placeholder = { Text(UiStrings.customPromptPlaceholder) },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title, prompt) }) { Text(UiStrings.save) }
        },
        dismissButton = {
            Row {
                if (canDelete) {
                    TextButton(onClick = onDelete) {
                        Text(UiStrings.deleteStyle, color = RecordingRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text(UiStrings.cancel) }
            }
        }
    )
}
