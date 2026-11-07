package com.aikeybot.keyboard.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Данные языковых раскладок: без дублей, с рядами правильной формы. */
class LanguageLayoutsTest {

    @Test
    fun every_layout_has_three_rows_without_empty_keys() {
        LanguageLayouts.all.forEach { language ->
            assertEquals("${language.id}: ряды", 3, language.rows.size)
            language.rows.forEach { row ->
                assertTrue("${language.id}: пустой ряд", row.isNotEmpty())
                row.forEach { letter ->
                    assertTrue("${language.id}: пустая клавиша", letter.isNotBlank())
                }
            }
        }
    }

    @Test
    fun ids_are_unique_and_findable() {
        val ids = LanguageLayouts.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals("de", LanguageLayouts.byId("de")?.id)
        assertEquals(null, LanguageLayouts.byId("zz"))
    }

    @Test
    fun letters_are_not_duplicated_inside_a_layout() {
        LanguageLayouts.all.forEach { language ->
            val letters = language.rows.flatten()
            assertEquals("${language.id}: дубли букв", letters.size, letters.toSet().size)
        }
    }

    @Test
    fun long_press_variants_belong_to_real_letters() {
        LanguageLayouts.all.forEach { language ->
            language.longPress.forEach { (letter, variants) ->
                assertTrue(
                    "${language.id}: нет буквы $letter",
                    language.rows.flatten().any { it.first().lowercaseChar() == letter }
                )
                assertTrue("${language.id}: пустые варианты", variants.isNotEmpty())
            }
        }
    }

    @Test
    fun russian_keeps_soft_sign_variant() {
        assertEquals(listOf("ъ"), LanguageLayouts.russian.longPress['ь'])
        assertNotNull(LanguageLayouts.byId("ru"))
    }
}
