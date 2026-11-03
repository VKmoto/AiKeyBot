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
}