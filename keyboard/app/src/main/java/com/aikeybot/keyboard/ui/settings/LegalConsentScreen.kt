package com.aikeybot.keyboard.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikeybot.keyboard.ui.UiStrings
import com.aikeybot.keyboard.ui.theme.*

/** Обязательный экран принятия legal-документов до запроса разрешений. */
@Composable
fun LegalConsentScreen(
    isDark: Boolean,
    onOpenLink: (String) -> Unit,
    onAccept: () -> Unit
) {
    val background = if (isDark) DarkBackground else LightBackground
    val textColor = if (isDark) DarkKeyText else LightKeyText
    val accent = if (isDark) AiAccentLight else AiAccent
    val links = listOf(
        UiStrings.legalTerms to "https://aikeybot.ru/legal/terms-of-use",
        UiStrings.legalPrivacy to "https://aikeybot.ru/legal/privacy-policy",
        UiStrings.legalConsent to "https://aikeybot.ru/legal/consent-personal-data",
        UiStrings.legalPayment to "https://aikeybot.ru/legal/payment-refund",
        UiStrings.legalAi to "https://aikeybot.ru/legal/ai-notice",
        UiStrings.legalRequisites to "https://aikeybot.ru/legal/requisites",
        UiStrings.legalLicenses to "https://aikeybot.ru/legal/third-party-notices"
    )

    Surface(modifier = Modifier.fillMaxSize(), color = background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("AiKeyBot", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = accent)
            Text(
                UiStrings.legalTitle,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = textColor
            )
            Text(UiStrings.legalLead, fontSize = 15.sp, color = textColor.copy(alpha = 0.85f))

            links.forEach { (label, url) ->
                TextButton(
                    onClick = { onOpenLink(url) },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                ) {
                    Text(
                        label,
                        color = accent,
                        fontSize = 14.sp,
                        textDecoration = TextDecoration.Underline
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onAccept,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(UiStrings.legalContinue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                UiStrings.legalSupport,
                fontSize = 12.sp,
                color = textColor.copy(alpha = 0.6f)
            )
        }
    }
}
