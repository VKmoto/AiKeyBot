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
}
