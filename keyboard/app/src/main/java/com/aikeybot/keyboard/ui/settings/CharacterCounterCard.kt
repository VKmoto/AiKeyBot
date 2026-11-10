package com.aikeybot.keyboard.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.SettingsManager
import com.aikeybot.keyboard.ui.LiteraryMilestone
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

/**
 * Счётчик набранных символов в виде пишущей машинки.
 *
 * Ступени — известные произведения: порог каждой ступени примерно равен
 * количеству знаков в книге (с пробелами). Точные издания отличаются, поэтому
 * в подписи стоит «≈».
 */
private fun milestoneFor(total: Long, milestones: List<LiteraryMilestone>): LiteraryMilestone =
    milestones.last { total >= it.at }

private fun nextMilestone(total: Long, milestones: List<LiteraryMilestone>): LiteraryMilestone? =
    milestones.firstOrNull { it.at > total }

private fun formatted(total: Long): String =
    total.toString().reversed().chunked(3).joinToString(" ").reversed()

@Composable
fun CharacterCounterCard(settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    var total by remember { mutableStateOf(settingsManager.typedChars) }
    val milestones = remember { UiStrings.literaryMilestones }

    // Экран настроек открывается поверх клавиатуры — обновляем число при входе.
    LaunchedEffect(Unit) { total = settingsManager.typedChars }

    val current = milestoneFor(total, milestones)
    val next = nextMilestone(total, milestones)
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
                Text(UiStrings.counterTitle, fontSize = 12.sp, color = textColor.copy(alpha = 0.65f))
                Text("📖", fontSize = 20.sp)
            }

            Text(
                text = formatted(total),
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (isDark) AiAccentLight else SearchBlue
            )

            Text(
                text = UiStrings.counterSummary(formatted(total), total / 1800),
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
                text = if (next == null) {
                    UiStrings.counterMax
                } else {
                    UiStrings.counterNext(next.title, formatted(next.at - total))
                },
                fontSize = 10.sp,
                color = textColor.copy(alpha = 0.55f)
            )

            Text(
                text = UiStrings.counterStep(
                    current.title,
                    if (current.at > 0) formatted(current.at) else null
                ),
                fontSize = 10.sp,
                color = textColor.copy(alpha = 0.5f)
            )
        }
    }
}
