package com.aikeybot.keyboard.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutProviderTest {

    @Test
    fun ru_layout_has_four_rows() {
        assertEquals(4, KeyboardLayoutProvider.ruLayout.size)
    }

    @Test
    fun ru_first_row_starts_with_yot() {
        assertEquals("й", KeyboardLayoutProvider.ruLayout[0][0].primaryText)
    }

    @Test
    fun en_first_row_is_qwerty() {
        assertEquals("q", KeyboardLayoutProvider.enLayout[0][0].primaryText)
    }

    @Test
    fun every_layout_has_core_actions() {
        val layouts = listOf(
            KeyboardLayoutProvider.ruLayout,
            KeyboardLayoutProvider.enLayout,
            KeyboardLayoutProvider.symbolsLayout
        )
        layouts.forEach { layout ->
            val actions = layout.flatten().map { it.action }
            assertTrue(actions.contains(KeyAction.SPACE))
            assertTrue(actions.contains(KeyAction.DELETE))
            assertTrue(actions.contains(KeyAction.ENTER))
        }
    }

    @Test
    fun letters_layouts_have_language_switch() {
        assertTrue(KeyboardLayoutProvider.ruLayout[3].any { it.action == KeyAction.SWITCH_LANGUAGE })
        assertTrue(KeyboardLayoutProvider.enLayout[3].any { it.action == KeyAction.SWITCH_LANGUAGE })
    }

    @Test
    fun symbols_layout_has_switch_back_to_letters() {
        assertTrue(KeyboardLayoutProvider.symbolsLayout[3].any { it.action == KeyAction.SWITCH_TO_LETTERS })
    }

    @Test
    fun german_layout_is_qwertz_with_umlauts() {
        val first = KeyboardLayoutProvider.deLayout[0].map { it.primaryText }
        assertTrue(first.contains("z"))
        assertTrue(KeyboardLayoutProvider.deLayout[2].any { it.primaryText == "ß" })
    }

    @Test
    fun french_layout_is_azerty() {
        val first = KeyboardLayoutProvider.frLayout[0].map { it.primaryText }
        assertEquals("a", first.first())
        assertTrue(first.contains("z"))
    }

    @Test
    fun spanish_layout_has_enye() {
        assertTrue(KeyboardLayoutProvider.esLayout[1].any { it.primaryText == "ñ" })
    }

    @Test
    fun layout_for_covers_every_type() {
        KeyboardLayoutType.values().forEach { type ->
            val layout = KeyboardLayoutProvider.layoutFor(type)
            assertTrue("пустая раскладка $type", layout.isNotEmpty())
            assertTrue(layout.flatten().any { it.action == KeyAction.SPACE })
        }
    }

    @Test
    fun accents_are_offered_on_long_press() {
        val frenchE = KeyboardLayoutProvider.frLayout.flatten().first { it.primaryText == "e" }
        assertTrue(frenchE.longPress.contains("é"))
        // Несколько вариантов — подсказка в углу не нужна, нужен список.
        assertEquals(null, frenchE.secondaryText)

        val umlaut = KeyboardLayoutProvider.deLayout.flatten().first { it.primaryText == "ü" }
        assertEquals("ü", umlaut.primaryText)
    }

    @Test
    fun ukrainian_layout_has_specific_letters() {
        val letters = KeyboardLayoutProvider.ukLayout.flatten().map { it.primaryText }
        assertTrue(letters.contains("ї"))
        assertTrue(letters.contains("і"))
        assertTrue(letters.contains("є"))
        assertTrue(letters.contains("ґ"))
    }

    @Test
    fun turkish_layout_has_dotless_i_and_cedilla() {
        val letters = KeyboardLayoutProvider.trLayout.flatten().map { it.primaryText }
        assertTrue(letters.contains("ı"))
        assertTrue(letters.contains("ş"))
        assertTrue(letters.contains("ğ"))
        assertTrue(letters.contains("ç"))
    }

    @Test
    fun polish_portuguese_and_italian_offer_diacritics() {
        val polish = KeyboardLayoutProvider.plLayout.flatten().first { it.primaryText == "a" }
        assertEquals("ą", polish.secondaryText)

        val portuguese = KeyboardLayoutProvider.ptLayout.flatten().first { it.primaryText == "c" }
        assertEquals("ç", portuguese.secondaryText)

        val italian = KeyboardLayoutProvider.itLayout.flatten().first { it.primaryText == "e" }
        assertTrue(italian.longPress.contains("è"))
    }

    @Test
    fun accents_have_badges_when_they_are_single() {
        val spanishN = KeyboardLayoutProvider.esLayout.flatten().first { it.primaryText == "n" }
        assertEquals("ñ", spanishN.secondaryText)
    }
}
