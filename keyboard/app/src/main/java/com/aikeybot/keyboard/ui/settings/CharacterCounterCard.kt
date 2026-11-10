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
import com.aikeybot.keyboard.ui.theme.*

/**
 * Счётчик набранных символов в виде пишущей машинки.
 *
 * Ступени — известные произведения: порог каждой ступени примерно равен
 * количеству знаков в книге (с пробелами). Точные издания отличаются, поэтому
 * в подписи стоит «≈».
 */
private data class Milestone(val at: Long, val title: String)

private val MILESTONES = listOf(
    Milestone(0, "Чистый лист"),
    Milestone(10_000, "Сказка о рыбаке и рыбке"),
    Milestone(50_000, "Муму"),
    Milestone(165_000, "Евгений Онегин"),
    Milestone(210_000, "Капитанская дочка"),
    Milestone(749_000, "Мастер и Маргарита"),
    Milestone(1_070_000, "Преступление и наказание"),
    Milestone(2_967_000, "Война и мир"),
)

private fun milestoneFor(total: Long): Milestone =
    MILESTONES.last { total >= it.at }

private fun nextMilestone(total: Long): Milestone? =
    MILESTONES.firstOrNull { it.at > total }

private fun formatted(total: Long): String =
    total.toString().reversed().chunked(3).joinToString(" ").reversed()

@Composable
fun CharacterCounterCard(settingsManager: SettingsManager, isDark: Boolean) {
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    var total by remember { mutableStateOf(settingsManager.typedChars) }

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
                Text("🖨 Пишущая машинка", fontSize = 12.sp, color = textColor.copy(alpha = 0.65f))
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
                text = "${formatted(total)} символов. Это ~${total / 1800} страниц книги; машинка не устала.",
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
                    "Вы перепечатали «Войну и мир». Дальше — только бессмертие."
                } else {
                    "До «${next.title}» осталось ${formatted(next.at - total)} символов"
                },
                fontSize = 10.sp,
                color = textColor.copy(alpha = 0.55f)
            )

            Text(
                text = "Ступень: «${current.title}»" +
                    if (current.at > 0) " · ≈${formatted(current.at)}" else "",
                fontSize = 10.sp,
                color = textColor.copy(alpha = 0.5f)
            )
        }
    }
}
