package com.aikeybot.keyboard.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Глобус листает только включённые языки. */
class LayoutCycleTest {

    @Test
    fun cycles_through_enabled_languages_only() {
        val enabled = setOf("ru", "de")
        assertEquals(
            listOf(KeyboardLayoutType.RU, KeyboardLayoutType.DE),
            LayoutCycle.languages(enabled)
        )
        assertEquals(KeyboardLayoutType.DE, LayoutCycle.next(KeyboardLayoutType.RU, enabled))
        assertEquals(KeyboardLayoutType.RU, LayoutCycle.next(KeyboardLayoutType.DE, enabled))
    }

    @Test
    fun symbols_page_returns_to_first_enabled_language() {
        // Порядок — канонический (RU, EN, DE, FR, ES), не порядок ввода в наборе:
        // из {de, en} первым идёт английский.
        assertEquals(
            listOf(KeyboardLayoutType.EN, KeyboardLayoutType.DE),
            LayoutCycle.languages(setOf("de", "en"))
        )
        assertEquals(
            KeyboardLayoutType.EN,
            LayoutCycle.next(KeyboardLayoutType.SYMBOLS, setOf("de", "en"))
        )
    }

    @Test
    fun empty_set_falls_back_to_russian_and_english() {
        assertEquals(
            listOf(KeyboardLayoutType.RU, KeyboardLayoutType.EN),
            LayoutCycle.languages(emptySet())
        )
    }

    @Test
    fun single_language_stays_in_place() {
        assertEquals(KeyboardLayoutType.FR, LayoutCycle.next(KeyboardLayoutType.FR, setOf("fr")))
    }

    @Test
    fun restore_uses_saved_language_when_it_is_enabled() {
        assertEquals(
            KeyboardLayoutType.DE,
            LayoutCycle.restore("de", setOf("ru", "de"))
        )
    }

    @Test
    fun restore_falls_back_when_saved_language_was_disabled() {
        assertEquals(
            KeyboardLayoutType.RU,
            LayoutCycle.restore("de", setOf("ru", "en"))
        )
    }

    @Test
    fun restore_handles_unknown_saved_value() {
        assertEquals(
            KeyboardLayoutType.EN,
            LayoutCycle.restore("zz", setOf("en"))
        )
    }

    @Test
    fun after_symbols_restores_saved_language() {
        val enabled = setOf("en", "ru", "de")

        assertEquals(
            KeyboardLayoutType.DE,
            LayoutCycle.afterSymbols(KeyboardLayoutType.DE, enabled)
        )
        assertEquals(
            KeyboardLayoutType.RU,
            LayoutCycle.afterSymbols(KeyboardLayoutType.RU, enabled)
        )
    }

    @Test
    fun after_symbols_falls_back_when_saved_language_disabled() {
        // Канонический порядок раскладок начинается с RU, поэтому первый
        // включённый язык здесь — русский, а не английский.
        val enabled = setOf("en", "ru")

        assertEquals(
            KeyboardLayoutType.RU,
            LayoutCycle.afterSymbols(KeyboardLayoutType.DE, enabled)
        )
        assertEquals(
            KeyboardLayoutType.RU,
            LayoutCycle.afterSymbols(null, enabled)
        )
    }
}
