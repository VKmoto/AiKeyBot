package com.aikeybot.keyboard.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.ui.theme.*

private data class Milestone(val at: Long, val title: String, val emoji: String)

private val MILESTONES = listOf(
    Milestone(0, "Новичок", "🌱"),
    Milestone(1_000, "Бегун", "🏃"),
    Milestone(10_000, "Писатель", "✍️"),
    Milestone(50_000, "Романист", "📚"),
    Milestone(100_000, "Легенда", "🏆"),
    Milestone(1_000_000, "Клавиатурный бог", "👑"),
)

private fun milestoneFor(total: Long): Milestone =
    MILESTONES.last { total >= it.at }

private fun nextMilestone(total: Long): Milestone? =
    MILESTONES.firstOrNull { it.at > total }

private fun formatted(total: Long): String =
    total.toString().reversed().chunked(3).joinToString(" ").reversed()

private fun styleLabel(style: String): String = when (style) {
    "pet" -> "🐣 Питомец"
    "space" -> "🚀 Одометр"
    else -> "🖨 Машинка"
}

@Composable
fun CharacterCounterCard(settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    var total by remember { mutableStateOf(settingsManager.typedChars) }
    var style by remember { mutableStateOf(settingsManager.counterStyle) }

    // Экран настроек открывается поверх клавиатуры — обновляем число при входе.
    LaunchedEffect(Unit) { total = settingsManager.typedChars }

    val current = milestoneFor(total)
    val next = nextMilestone(total)
    val progress = if (next == null || next.at == current.at) 1f else
        ((total - current.at).toFloat() / (next.at - current.at).toFloat()).coerceIn(0f, 1f)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("⌨️ Счётчик символов", fontSize = 12.sp, color = textColor.copy(alpha = 0.65f))
                Text(current.emoji, fontSize = 22.sp)
            }

            Text(
                text = formatted(total),
                fontSize = if (style == "space") 30.sp else 34.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = if (style == "typewriter") FontFamily.Monospace else FontFamily.Default,
                color = if (isDark) AiAccentLight else SearchBlue
            )

            Text(
                text = when (style) {
                    "pet" -> "Питомец съел ${formatted(total)} символов и вырос до «${current.title}»."
                    "space" -> "${formatted(total)} м набрано. До Луны — ${"%.2f".format(total / 384_400_000.0 * 100)}%."
                    else -> "${formatted(total)} символов. Это ~${total / 1800} страниц книги; машинка не устала."
                },
                fontSize = 12.sp,
                color = textColor.copy(alpha = 0.8f)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(textColor.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(if (isDark) AiAccentLight else AiAccent)
                )
            }

            Text(
                text = if (next == null) "Максимальный уровень. Пора писать мемуары."
                else "До «${next.title}» осталось ${formatted(next.at - total)} символов",
                fontSize = 10.sp,
                color = textColor.copy(alpha = 0.55f)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("typewriter", "pet", "space").forEach { variant ->
                    TextButton(
                        onClick = {
                            style = variant
                            settingsManager.counterStyle = variant
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(
                            styleLabel(variant),
                            fontSize = 10.sp,
                            color = if (style == variant) (if (isDark) AiAccentLight else AiAccent)
                            else textColor.copy(alpha = 0.5f),
                            fontWeight = if (style == variant) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}
