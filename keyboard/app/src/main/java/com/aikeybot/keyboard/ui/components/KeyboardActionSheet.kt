package com.aikeybot.keyboard.ui.components

import com.aikeybot.keyboard.ui.UiStrings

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.data.CustomStyle
import com.aikeybot.keyboard.network.PlaceOption
import com.aikeybot.keyboard.ui.theme.*

/**
 * Типы активных модальных шторок
 */
sealed class ModalSheetType {
    object None : ModalSheetType()
    object ToneOfVoice : ModalSheetType()
    object Translate : ModalSheetType()
    object Emoji : ModalSheetType()
    data class SmartReply(val replies: List<String>) : ModalSheetType()
    data class Places(val options: List<PlaceOption>) : ModalSheetType()
}

/** Стандартный набор эмодзи для быстрой вставки. */
private val EMOJIS = listOf(
    "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣",
    "🙂", "🙃", "😉", "😊", "😇", "🥰", "😍", "🤩",
    "😘", "😗", "😚", "😙", "🥲", "😋", "😛", "😜",
    "🤪", "😝", "🤑", "🤗", "🤭", "🤫", "🤔", "🤐",
    "🤨", "😐", "😑", "😶", "😏", "😒", "🙄", "😬",
    "🤥", "😌", "😔", "😪", "🤤", "😴", "😷", "🤒",
    "🤕", "🤢", "🤮", "🤧", "🥵", "🥶", "🥴", "😵",
    "🤯", "🤠", "🥳", "🥸", "😎", "🤓", "🧐", "😕",
    "😟", "🙁", "☹️", "😮", "😯", "😲", "😳", "🥺",
    "😦", "😧", "😨", "😰", "😥", "😢", "😭", "😱",
    "😖", "😣", "😞", "😓", "😩", "😫", "🥱", "😤",
    "😡", "😠", "🤬", "😈", "👿", "💀", "☠️", "🤡",
    "👍", "👎", "👌", "👊", "✊", "🤞", "🤟", "🤘",
    "👋", "🤚", "🖐️", "✋", "🤝", "🙌", "👐", "🤲",
    "🙏", "🤛", "🤜", "👀", "👁️", "👅", "👄", "💋",
    "💪", "🦾", "🧠", "🫀", "🦷", "🦴", "❤️", "🧡",
    "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔",
    "❣️", "💕", "💞", "💓", "💗", "💖", "🐶", "🐱",
    "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯",
    "🦁", "🐮", "🐷", "🐸", "🐔", "🐧", "🐦", "🦅",
    "🦄", "🐝", "🦋", "🌻", "🌷", "🌹", "🍀", "🍃",
    "🌳", "🌴", "🌵", "🌾", "🍄", "☀️", "🌞", "🌙",
    "⭐", "🌟", "💫", "⚡", "🔥", "💧", "⛈️", "❄️",
    "🌈", "⛅", "🌪️", "🌊", "🌍", "🍎", "🍏", "🍊",
    "🍋", "🍌", "🍉", "🍇", "🍓", "🥝", "🥥", "🍍",
    "🥭", "🥜", "🍫", "🍩", "🎂", "🍰", "🧁", "🍪",
    "☕", "🍵", "🥤", "🍺", "🍷", "🥂", "🍽️", "🍕",
    "🍟", "🍔", "🍜", "🍞", "🧀", "🚗", "🚕", "🚙",
    "🚌", "🚂", "✈️", "🛫", "🛸", "🚀", "🛰️", "🏠",
    "🏢", "🏥", "🏫", "🏭", "🗼", "🗽", "🏖️", "🏔️",
    "🌋", "⛰️", "🗺️", "🧭", "📍", "📱", "💻", "⌨️",
    "🖥️", "💽", "💾", "📷", "📸", "📹", "🎧", "🎤",
    "📚", "📖", "📝", "✏️", "📎", "📋", "📅", "📈",
    "📉", "📊", "💰", "💳", "💎", "🏆", "🎯", "🧩",
    "🔧", "🔨", "🧰", "💡", "✅", "✔️", "❌", "❗",
    "❓", "❕", "⬆️", "⬇️", "⬅️", "➡️", "🔙", "🔚",
    "🔃", "🆕", "🆓", "💯", "🔝", "📢", "📣", "🔔",
    "🔕", "💬", "💭"
)

@Composable
fun KeyboardActionSheet(
    sheetType: ModalSheetType,
    onClose: () -> Unit,
    onToneSelected: (String) -> Unit,
    onLanguageSelected: (String) -> Unit,
    onReplySelected: (String) -> Unit,
    onEmojiSelected: (String) -> Unit,
    onPlaceSelected: (PlaceOption) -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean,
    customStyles: List<CustomStyle> = emptyList(),
    toneUsage: Map<String, Int> = emptyMap(),
    languageUsage: Map<String, Int> = emptyMap()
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
                        is ModalSheetType.ToneOfVoice -> UiStrings.toneTitle
                        is ModalSheetType.Translate -> UiStrings.translateTitle
                        is ModalSheetType.SmartReply -> UiStrings.smartReplyTitle
                        is ModalSheetType.Emoji -> UiStrings.emojiTitle
                        is ModalSheetType.Places -> UiStrings.placesTitle
                        else -> ""
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = textColor
                )

                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = UiStrings.close,
                        tint = textColor.copy(alpha = 0.6f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Содержимое шторки в зависимости от режима
            when (sheetType) {
                is ModalSheetType.ToneOfVoice -> {
                    val baseTones = listOf(
                        UiStrings.toneBusiness to UiStrings.toneBusinessDesc,
                        UiStrings.toneFriendly to UiStrings.toneFriendlyDesc,
                        UiStrings.toneShort to UiStrings.toneShortDesc,
                        UiStrings.toneSelling to UiStrings.toneSellingDesc
                    )
                    val customTones = customStyles
                        .filter { it.title.isNotBlank() }
                        .map { it.title to it.prompt.ifBlank { UiStrings.customPromptLabel } }
                    // Самые используемые стили — сверху; список прокручивается.
                    val tones = (baseTones + customTones).sortedByDescending { (name, _) -> toneUsage[name] ?: 0 }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(tones) { (name, desc) ->
                            ToneItem(name = name, desc = desc, bg = cardBg, textColor = textColor) {
                                onToneSelected(name)
                            }
                        }
                    }
                }

                is ModalSheetType.Translate -> {
                    // Языки, которые понимает LLM-переводчик (ISO-коды).
                    // Включая русский (обратный перевод) и языки постсоветского пространства.
                    val languages = listOf(
                        ("🇷🇺" + " " + UiStrings.languageName("ru", "Русский")) to "ru",
                        ("🇬🇧" + " " + UiStrings.languageName("en", "Английский")) to "en",
                        ("🇪🇸" + " " + UiStrings.languageName("es", "Испанский")) to "es",
                        ("🇩🇪" + " " + UiStrings.languageName("de", "Немецкий")) to "de",
                        ("🇫🇷" + " " + UiStrings.languageName("fr", "Французский")) to "fr",
                        ("🇮🇹" + " " + UiStrings.languageName("it", "Итальянский")) to "it",
                        ("🇵🇹" + " " + UiStrings.languageName("pt", "Португальский")) to "pt",
                        ("🇹🇷" + " " + UiStrings.languageName("tr", "Турецкий")) to "tr",
                        ("🇵🇱" + " " + UiStrings.languageName("pl", "Польский")) to "pl",
                        ("🇺🇦" + " " + UiStrings.languageName("uk", "Украинский")) to "uk",
                        ("🇧🇾" + " " + UiStrings.languageName("be", "Белорусский")) to "be",
                        ("🇰🇿" + " " + UiStrings.languageName("kk", "Казахский")) to "kk",
                        ("🇺🇿" + " " + UiStrings.languageName("uz", "Узбекский")) to "uz",
                        ("🇰🇬" + " " + UiStrings.languageName("ky", "Киргизский")) to "ky",
                        ("🇹🇯" + " " + UiStrings.languageName("tg", "Таджикский")) to "tg",
                        ("🇹🇲" + " " + UiStrings.languageName("tk", "Туркменский")) to "tk",
                        ("🇦🇿" + " " + UiStrings.languageName("az", "Азербайджанский")) to "az",
                        ("🇦🇲" + " " + UiStrings.languageName("hy", "Армянский")) to "hy",
                        ("🇬🇪" + " " + UiStrings.languageName("ka", "Грузинский")) to "ka",
                        ("🇲🇩" + " " + UiStrings.languageName("ro", "Румынский")) to "ro",
                        ("🇱🇻" + " " + UiStrings.languageName("lv", "Латышский")) to "lv",
                        ("🇱🇹" + " " + UiStrings.languageName("lt", "Литовский")) to "lt",
                        ("🇪🇪" + " " + UiStrings.languageName("et", "Эстонский")) to "et",
                        ("🏳️" + " " + UiStrings.languageName("tt", "Татарский")) to "tt",
                        ("🇨🇳" + " " + UiStrings.languageName("zh", "Китайский")) to "zh",
                        ("🇯🇵" + " " + UiStrings.languageName("ja", "Японский")) to "ja",
                        ("🇰🇷" + " " + UiStrings.languageName("ko", "Корейский")) to "ko",
                        ("🇸🇦" + " " + UiStrings.languageName("ar", "Арабский")) to "ar",
                        ("🇮🇳" + " " + UiStrings.languageName("hi", "Хинди")) to "hi",
                        ("🇮🇱" + " " + UiStrings.languageName("he", "Иврит")) to "he"
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(languages.sortedByDescending { (_, code) -> languageUsage[code] ?: 0 }.chunked(2)) { rowLanguages ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowLanguages.forEach { (label, langCode) ->
                                    Button(
                                        onClick = { onLanguageSelected(langCode) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = cardBg),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = textColor,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                repeat(2 - rowLanguages.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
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

                is ModalSheetType.Places -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(sheetType.options) { place ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlaceSelected(place) },
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = place.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = textColor
                                    )
                                    Text(
                                        text = place.address,
                                        fontSize = 10.sp,
                                        color = textColor.copy(alpha = 0.6f),
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }

                is ModalSheetType.Emoji -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(EMOJIS.chunked(8)) { rowEmojis ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                rowEmojis.forEach { emoji ->
                                    Text(
                                        text = emoji,
                                        fontSize = 26.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { onEmojiSelected(emoji) }
                                            .padding(vertical = 4.dp)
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
        // weight(1f) обязателен: без него длинный промпт занимал всю ширину строки,
        // и подпись «Выбрать» измерялась последней и сжималась в ноль — её не было видно.
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = desc,
                fontSize = 10.sp,
                color = textColor.copy(alpha = 0.6f),
                // Промпт может быть длиной в пару предложений; строка должна
                // оставаться компактной, чтобы в шторку влезало несколько стилей.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = UiStrings.choose,
            fontSize = 11.sp,
            color = AiAccent,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
