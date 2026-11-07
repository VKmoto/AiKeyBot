package com.aikeybot.keyboard.swipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Подсказки должны повторять регистр набранного префикса. */
class WordPredictorTest {

    private val predictor = WordPredictor(
        listOf(
            WordEntry("привет", 1000),
            WordEntry("приветствие", 500),
            WordEntry("приветик", 100),
            WordEntry("пока", 800),
            WordEntry("я", 900)
        )
    )

    @Test
    fun lowercase_prefix_keeps_suggestions_lowercase() {
        assertEquals(
            listOf("привет", "пока", "приветствие", "приветик"),
            predictor.suggest("п", limit = 10)
        )
    }

    @Test
    fun uppercase_prefix_capitalizes_suggestions() {
        assertEquals(
            listOf("Привет", "Пока", "Приветствие", "Приветик"),
            predictor.suggest("П", limit = 10)
        )
    }

    @Test
    fun caps_lock_prefix_uppercases_whole_word() {
        assertEquals(
            listOf("ПРИВЕТ", "ПРИВЕТСТВИЕ", "ПРИВЕТИК"),
            predictor.suggest("ПР", limit = 10)
        )
    }

    @Test
    fun match_case_keeps_proper_nouns() {
        assertEquals("Москва", matchCase("Москва", "М"))
        assertEquals("Москва", matchCase("Москва", "м"))
        assertEquals("москва", matchCase("москва", "м"))
        assertEquals("Привет", matchCase("привет", "П"))
        assertEquals("ПРИВЕТ", matchCase("привет", "ПР"))
    }

    @Test
    fun one_letter_words_are_not_suggested() {
        assertTrue(predictor.suggest("я", limit = 10).isEmpty())
    }
}
