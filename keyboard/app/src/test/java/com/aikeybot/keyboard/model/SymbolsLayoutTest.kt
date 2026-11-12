package com.aikeybot.keyboard.model

import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolsLayoutTest {

    private fun symbols(rows: List<List<KeyModel>>): List<String> =
        rows.flatten()
            .filter { it.action == KeyAction.NONE }
            .mapNotNull { it.primaryText.takeIf { text -> text.length == 1 && text != " " } }

    private val first = symbols(KeyboardLayoutProvider.symbolsLayout)
    private val second = symbols(KeyboardLayoutProvider.symbols2Layout)

    @Test
    fun underscore_and_ruble_are_on_the_first_symbols_page() {
        assertTrue("underscore must be available", "_" in first)
        assertTrue("ruble sign must be available", "₽" in first)
        assertTrue("dollar moves to the second page", "$" !in first && "$" in second)
    }

    @Test
    fun percent_is_no_longer_duplicated() {
        assertTrue("%" !in first)
        assertTrue("%" in second)
    }

    @Test
    fun only_bottom_row_punctuation_may_repeat() {
        // Точка и запятая — служебные клавиши нижнего ряда на обеих страницах;
        // твёрдый знак живёт в буквенной раскладке и тоже разрешён.
        val duplicated = first.intersect(second.toSet()) - setOf(",", ".", "ъ")
        assertTrue("unexpected duplicate symbols: $duplicated", duplicated.isEmpty())
    }
}
