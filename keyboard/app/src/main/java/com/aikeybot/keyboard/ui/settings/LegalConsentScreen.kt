package com.aikeybot.keyboard.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

private data class LegalLink(val title: String, val hint: String, val url: String)

/** Обязательный экран принятия legal-документов до запроса разрешений. */
@Composable
fun LegalConsentScreen(
    isDark: Boolean,
    onOpenLink: (String) -> Unit,
    onAccept: () -> Unit
) {
    val background = if (isDark) DarkBackground else LightBackground
    val card = if (isDark) Color(0xFF232326) else Color.White
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val muted = if (isDark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val border = if (isDark) Color(0xFF3A3A40) else Color(0xFFE5E7EB)
    val accent = if (isDark) AiAccentLight else AiAccent
    val onAccent = if (isDark) Color(0xFF111827) else Color.White

    val links = listOf(
        LegalLink(
            UiStrings.legalOffer,
            UiStrings.legalOfferHint,
            "https://aikeybot.ru/legal/public-offer"
        ),
        LegalLink(
            UiStrings.legalPrivacy,
            UiStrings.legalPrivacyHint,
            "https://aikeybot.ru/legal/privacy-policy"
        ),
        LegalLink(
            UiStrings.legalConsent,
            UiStrings.legalConsentHint,
            "https://aikeybot.ru/legal/consent-personal-data"
        )
    )

    Surface(modifier = Modifier.fillMaxSize(), color = background) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = 20.dp, bottom = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent)
                            .clearAndSetSemantics { },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "A",
                            color = onAccent,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        "AiKeyBot",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))
                Text(
                    UiStrings.legalTitle,
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3f).sp,
                    color = textColor
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    UiStrings.legalSubtitle,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = muted
                )
                Spacer(modifier = Modifier.height(24.dp))

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = card,
                    border = BorderStroke(1.dp, border)
                ) {
                    Column {
                        links.forEachIndexed { index, link ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics(mergeDescendants = true) { }
                                    .clickable(role = Role.Button) { onOpenLink(link.url) }
                                    .padding(horizontal = 16.dp, vertical = 15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        link.title,
                                        fontSize = 15.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = textColor
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        link.hint,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = muted
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "\u203A",
                                    fontSize = 24.sp,
                                    color = accent,
                                    fontWeight = FontWeight.Light
                                )
                            }
                            if (index < links.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp)
                                        .height(1.dp)
                                        .background(border)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    UiStrings.legalBrowserHint,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = muted
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 12.dp, bottom = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(border)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    UiStrings.legalLead,
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = muted,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onAccept,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    )
                ) {
                    Text(
                        UiStrings.legalContinue,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    UiStrings.legalSupport,
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = muted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
