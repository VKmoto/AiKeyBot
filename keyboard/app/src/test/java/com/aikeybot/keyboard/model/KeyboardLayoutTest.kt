package com.aikeybot.keyboard.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Вторые значения клавиш: «ь» -> «ъ», Enter -> «/». */
class KeyboardLayoutTest {

    @Test
    fun soft_sign_has_hard_sign_on_long_press() {
        val soft = KeyboardLayoutProvider.ruLayout[2].first { it.primaryText == "ь" }
        assertEquals("ъ", soft.secondaryText)
    }

    @Test
    fun only_soft_sign_gets_hard_sign_in_row() {
        val letters = KeyboardLayoutProvider.ruLayout[2].filter { it.secondaryText == "ъ" }
        assertEquals(1, letters.size)
    }

    @Test
    fun enter_has_slash_on_long_press_in_every_layout() {
        val layouts = listOf(
            KeyboardLayoutProvider.ruLayout,
            KeyboardLayoutProvider.enLayout,
            KeyboardLayoutProvider.symbolsLayout,
            KeyboardLayoutProvider.symbols2Layout
        )
        for (layout in layouts) {
            val enter = layout.last().first { it.action == KeyAction.ENTER }
            assertEquals("/", enter.secondaryText)
        }
    }

    @Test
    fun dot_keeps_comma_as_second_value() {
        val dot = KeyboardLayoutProvider.ruLayout.last().first { it.primaryText == "." }
        assertEquals(",", dot.secondaryText)
        assertTrue(KeyboardLayoutProvider.ruLayout[2].any { it.primaryText == "ь" })
    }
}
