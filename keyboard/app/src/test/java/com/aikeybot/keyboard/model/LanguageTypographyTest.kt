package com.aikeybot.keyboard.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Локализованная типографика и заглавные варианты акцентов. */
class LanguageTypographyTest {

    @Test
    fun quotes_follow_the_language() {
        assertEquals("„", LanguageTypography.quotes("de").first())
        assertEquals("«", LanguageTypography.quotes("fr").first())
        assertEquals("«", LanguageTypography.quotes("ru").first())
        assertEquals("\"", LanguageTypography.quotes(null).first())
    }

    @Test
    fun spanish_question_and_exclamation_marks() {
        assertEquals(listOf("¿"), LanguageTypography.variantsFor("?", "es"))
        assertEquals(listOf("¡"), LanguageTypography.variantsFor("!", "es"))
        assertTrue(LanguageTypography.variantsFor("?", "ru").isEmpty())
        assertTrue(LanguageTypography.variantsFor("!", "de").isEmpty())
    }

    @Test
    fun dashes_and_apostrophes_have_variants() {
        assertTrue(LanguageTypography.variantsFor("-", "ru").contains("–"))
        assertTrue(LanguageTypography.variantsFor("-", "ru").contains("—"))
        assertTrue(LanguageTypography.variantsFor("'", "fr").contains("’"))
    }

    @Test
    fun unknown_symbol_has_no_variants() {
        assertTrue(LanguageTypography.variantsFor("z", "de").isEmpty())
    }

    @Test
    fun turkish_casing_uses_dotless_i() {
        assertEquals("İ", LanguageTypography.uppercaseFor("i", "tr"))
        assertEquals("I", LanguageTypography.uppercaseFor("ı", "tr"))
        // Остальные языки используют обычный регистр.
        assertEquals("I", LanguageTypography.uppercaseFor("i", "ru"))
        assertEquals("İSTANBUL", LanguageTypography.uppercaseFor("istanbul", "tr"))
    }

    @Test
    fun uppercase_handles_umlauts_and_sharp_s() {
        assertEquals("ẞ", LanguageTypography.uppercase("ß"))
        assertEquals("Ñ", LanguageTypography.uppercase("ñ"))
        assertEquals("É", LanguageTypography.uppercase("é"))
        assertEquals("Æ", LanguageTypography.uppercase("æ"))
        assertEquals("*", LanguageTypography.uppercase("*"))
    }
}
