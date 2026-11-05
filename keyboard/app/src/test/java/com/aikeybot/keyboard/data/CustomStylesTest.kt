package com.aikeybot.keyboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Правила списка стилей: лимиты, нормализация и «сохранение по завершении».
 * Тесты чистые (JVM), потому что [CustomStyles] не зависит от Android.
 */
class CustomStylesTest {

    @Test
    fun upsert_adds_new_style_to_the_end() {
        val result = CustomStyles.upsert(emptyList(), -1, "  Дружелюбный  ", "  Пиши тепло  ")
        assertEquals(listOf(CustomStyle("Дружелюбный", "Пиши тепло")), result)
    }

    @Test
    fun upsert_replaces_style_at_index() {
        val styles = listOf(CustomStyle("A", "prompt A"), CustomStyle("B", "prompt B"))
        val result = CustomStyles.upsert(styles, 1, "B2", "prompt B2")
        assertEquals(listOf(CustomStyle("A", "prompt A"), CustomStyle("B2", "prompt B2")), result)
    }

    @Test
    fun upsert_does_not_add_blank_style() {
        val styles = listOf(CustomStyle("A", "prompt A"))
        assertEquals(styles, CustomStyles.upsert(styles, -1, "   ", ""))
    }

    @Test
    fun upsert_does_not_add_style_without_title() {
        // В шторке стиль выбирается по названию: без него стиль был бы невидимым.
        val styles = listOf(CustomStyle("A", "prompt A"))
        assertEquals(styles, CustomStyles.upsert(styles, -1, "   ", "только промпт"))
    }

    @Test
    fun upsert_removes_style_when_fields_are_cleared() {
        val styles = listOf(CustomStyle("A", "prompt A"), CustomStyle("B", "prompt B"))
        assertEquals(listOf(CustomStyle("B", "prompt B")), CustomStyles.upsert(styles, 0, "", ""))
    }

    @Test
    fun upsert_keeps_no_more_than_ten_styles() {
        val full = (1..CustomStyles.MAX_COUNT).map { CustomStyle("Стиль $it", "") }
        val result = CustomStyles.upsert(full, -1, "Одиннадцатый", "")
        assertEquals(CustomStyles.MAX_COUNT, result.size)
        assertTrue(result.none { it.title == "Одиннадцатый" })
    }

    @Test
    fun upsert_rejects_duplicates() {
        val styles = listOf(CustomStyle("A", "prompt A"))
        val result = CustomStyles.upsert(styles, -1, "A", "prompt A")
        assertEquals(styles, result)
    }

    @Test
    fun sanitize_trims_caps_lengths_and_drops_empty() {
        val longTitle = "я".repeat(CustomStyles.MAX_TITLE_LENGTH + 10)
        val longPrompt = "п".repeat(CustomStyles.MAX_PROMPT_LENGTH + 10)
        val result = CustomStyles.sanitize(
            listOf(
                CustomStyle("  Название  ", "  Промпт  "),
                CustomStyle("   ", "   "),
                CustomStyle(longTitle, longPrompt)
            )
        )
        assertEquals(2, result.size)
        assertEquals("Название", result[0].title)
        assertEquals("Промпт", result[0].prompt)
        assertEquals(CustomStyles.MAX_TITLE_LENGTH, result[1].title.length)
        assertEquals(CustomStyles.MAX_PROMPT_LENGTH, result[1].prompt.length)
    }

    @Test
    fun remove_deletes_only_valid_index() {
        val styles = listOf(CustomStyle("A", ""), CustomStyle("B", ""))
        assertEquals(listOf(CustomStyle("B", "")), CustomStyles.remove(styles, 0))
        assertEquals(styles, CustomStyles.remove(styles, 5))
    }

    @Test
    fun empty_style_is_blank() {
        assertTrue(CustomStyle("", "").isBlank)
        assertTrue(!CustomStyle("A", "").isBlank)
    }
}
