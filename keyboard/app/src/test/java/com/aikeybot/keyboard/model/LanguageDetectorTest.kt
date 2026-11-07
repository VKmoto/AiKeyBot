package com.aikeybot.keyboard.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Определение языка: подсказка поля, затем письменность текста. */
class LanguageDetectorTest {

    @Test
    fun locale_maps_to_language() {
        assertEquals(KeyboardLayoutType.RU, LanguageDetector.byLocale("ru-RU"))
        assertEquals(KeyboardLayoutType.EN, LanguageDetector.byLocale("en"))
        assertEquals(KeyboardLayoutType.DE, LanguageDetector.byLocale("de_DE"))
        assertNull(LanguageDetector.byLocale("zz"))
        assertNull(LanguageDetector.byLocale(null))
    }

    @Test
    fun script_detection_prefers_the_majority() {
        assertEquals(KeyboardLayoutType.RU, LanguageDetector.byScript("привет мир"))
        assertEquals(KeyboardLayoutType.EN, LanguageDetector.byScript("hello world"))
        assertEquals(KeyboardLayoutType.EN, LanguageDetector.byScript("hello мир"))
        assertEquals(KeyboardLayoutType.RU, LanguageDetector.byScript("привет hello"))
        assertNull(LanguageDetector.byScript("12345"))
        assertNull(LanguageDetector.byScript(""))
        assertNull(LanguageDetector.byScript(null))
    }

    @Test
    fun existing_text_wins_over_field_hint() {
        // В мессенджерах hintLocales бывает «en» даже в русском чате.
        val detected = LanguageDetector.detect(
            textBeforeCursor = "привет",
            hintLocales = listOf("en"),
            enabledIds = setOf("ru", "en"),
            current = KeyboardLayoutType.EN
        )
        assertEquals(KeyboardLayoutType.RU, detected)
    }

    @Test
    fun ukrainian_text_is_detected_by_specific_letters() {
        assertEquals(KeyboardLayoutType.UK, LanguageDetector.byScript("привіт світ"))
        assertEquals(KeyboardLayoutType.UK, LanguageDetector.byScript("їжак ґанок"))
        // Обычная кириллица без і/ї/є/ґ остаётся русской.
        assertEquals(KeyboardLayoutType.RU, LanguageDetector.byScript("привет мир"))
    }

    @Test
    fun hint_locale_used_for_empty_field() {
        val detected = LanguageDetector.detect(
            textBeforeCursor = "",
            hintLocales = listOf("de"),
            enabledIds = setOf("ru", "de"),
            current = KeyboardLayoutType.RU
        )
        assertEquals(KeyboardLayoutType.DE, detected)
    }

    @Test
    fun disabled_language_is_not_switched_to() {
        val detected = LanguageDetector.detect(
            textBeforeCursor = "hello",
            hintLocales = listOf("de"),
            enabledIds = setOf("ru"),
            current = KeyboardLayoutType.RU
        )
        assertNull(detected)
    }

    @Test
    fun script_switches_when_enabled_and_different() {
        val detected = LanguageDetector.detect(
            textBeforeCursor = "привет",
            hintLocales = emptyList(),
            enabledIds = setOf("ru", "en"),
            current = KeyboardLayoutType.EN
        )
        assertEquals(KeyboardLayoutType.RU, detected)
    }

    @Test
    fun no_change_when_language_already_current() {
        val detected = LanguageDetector.detect(
            textBeforeCursor = "hello",
            hintLocales = emptyList(),
            enabledIds = setOf("ru", "en"),
            current = KeyboardLayoutType.EN
        )
        assertNull(detected)
    }
}
