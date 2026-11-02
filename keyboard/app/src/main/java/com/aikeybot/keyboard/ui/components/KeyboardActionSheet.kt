package com.aikeybot.keyboard.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.network.OzonProductItem
import com.aikeybot.keyboard.ui.theme.*

/**
 * Типы активных модальных шторок
 */
sealed class ModalSheetType {
    object None : ModalSheetType()
    object ToneOfVoice : ModalSheetType()
    object Translate : ModalSheetType()
    data class SmartReply(val replies: List<String>) : ModalSheetType()
    data class OzonProducts(val products: List<OzonProductItem>) : ModalSheetType()
}

@Composable
fun KeyboardActionSheet(
    sheetType: ModalSheetType,
    onClose: () -> Unit,
    onToneSelected: (String) -> Unit,
    onLanguageSelected: (String) -> Unit,
    onReplySelected: (String) -> Unit,
    onProductSelected: (OzonProductItem) -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean
) {
    if (sheetType is ModalSheetType.None) return

    val bg = if (isDark) DarkBackground else LightBackground
    val cardBg = if (isDark) DarkKeyBackground else LightKeyBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(bg)
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Верхняя плашка заголовка со стрелкой/крестиком
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (sheetType) {
                        is ModalSheetType.ToneOfVoice -> "🎭 Выберите тон сообщения"
                        is ModalSheetType.Translate -> "🌐 Перевести текст на"
                        is ModalSheetType.SmartReply -> "💡 Варианты быстрого ответа"
                        is ModalSheetType.OzonProducts -> "🛍 Найденные товары на Ozon"
                        else -> ""
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = textColor
                )

                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Закрыть",
                        tint = textColor.copy(alpha = 0.6f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Содержимое шторки в зависимости от режима
            when (sheetType) {
                is ModalSheetType.ToneOfVoice -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tones = listOf(
                            "Деловой / Формальный" to "💼 Переписать официально для клиентов и руководства",
                            "Дружелюбный / Вежливый" to "🤝 Смягчить формулировки, добавить теплоты",
                            "Краткий / По делу" to "⚡ Выжимка сути, убрать лишнюю воду",
                            "Продающий оффер" to "🔥 Добавить выгоды и призыв к покупке"
                        )
                        tones.forEach { (name, desc) ->
                            ToneItem(name = name, desc = desc, bg = cardBg, textColor = textColor) {
                                onToneSelected(name)
                            }
                        }
                    }
                }

                is ModalSheetType.Translate -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val languages = listOf("Английский" to "en", "Испанский" to "es", "Китайский" to "zh", "Немецкий" to "de")
                        languages.forEach { (langName, langCode) ->
                            Button(
                                onClick = { onLanguageSelected(langCode) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = cardBg),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(text = langName, color = textColor, fontSize = 12.sp)
                            }
                        }
                    }
                }

                is ModalSheetType.SmartReply -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(sheetType.replies) { reply ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onReplySelected(reply) },
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = reply,
                                    modifier = Modifier.padding(10.dp),
                                    fontSize = 13.sp,
                                    color = textColor
                                )
                            }
                        }
                    }
                }

                is ModalSheetType.OzonProducts -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(sheetType.products) { product ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onProductSelected(product) },
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = product.title,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = textColor
                                        )
                                        Text(
                                            text = "${product.price}  •  ⭐ ${product.rating}",
                                            fontSize = 11.sp,
                                            color = OzonBlue,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = "Вставить ↵",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SuccessGreen,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun ToneItem(name: String, desc: String, bg: Color, textColor: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(text = name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textColor)
            Text(text = desc, fontSize = 10.sp, color = textColor.copy(alpha = 0.6f))
        }
        Text(text = "Выбрать", fontSize = 11.sp, color = AiAccent, fontWeight = FontWeight.SemiBold)
    }
}
