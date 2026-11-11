package com.aikeybot.keyboard.swipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Подсказки должны повторять регистр набранного префикса. */
class WordPredictorTest {

    /** Набор из ранних тестов подсказок: важен порядок по частоте и латиница. */
    private val prefixEntries = listOf(
        WordEntry("привет", 100),
        WordEntry("приветствие", 10),
        WordEntry("природа", 50),
        WordEntry("мир", 80),
        WordEntry("world", 70)
    )

    private val predictor = WordPredictor(
        listOf(
            WordEntry("привет", 1000),
            WordEntry("приветствие", 500),
            WordEntry("приветик", 100),
            WordEntry("пока", 800),
            WordEntry("телефон", 900),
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

    @Test
    fun correction_fixes_inserted_letter() {
        assertEquals("привет", predictor.correctionFor("приет"))
    }

    @Test
    fun correction_fixes_swapped_letters() {
        assertEquals("привет", predictor.correctionFor("пирвет"))
    }

    @Test
    fun correction_fixes_missing_letter() {
        assertEquals("телефон", predictor.correctionFor("телефн"))
    }

    @Test
    fun correction_keeps_the_typed_case() {
        assertEquals("Телефон", predictor.correctionFor("Телефн"))
    }

    @Test
    fun correction_finds_generated_plural_form() {
        val predictor = WordPredictor(
            listOf(WordEntry("правка", 2), WordEntry("правки", 2))
        )
        assertEquals("правки", predictor.correctionFor("првки"))
    }

    @Test
    fun low_frequency_lemma_can_fix_a_rare_typo() {
        val predictor = WordPredictor(
            listOf(WordEntry("прок", 1)),
            lemmaWords = setOf("прок")
        )
        assertEquals("прок", predictor.correctionFor("проки"))
    }

    @Test
    fun lemma_is_offered_before_word_forms() {
        val predictor = WordPredictor(
            listOf(WordEntry("правка", 100), WordEntry("правки", 200)),
            lemmaWords = setOf("правка")
        )
        assertEquals(listOf("правка", "правки"), predictor.suggest("прав", 4))
    }

    @Test
    fun correction_ignores_known_words() {
        assertNull(predictor.correctionFor("привет"))
        assertNull(predictor.correctionFor("пока"))
    }

    @Test
    fun correction_ignores_short_and_non_letter_words() {
        assertNull(predictor.correctionFor("пр"))
        assertNull(predictor.correctionFor("/crypto"))
        assertNull(predictor.correctionFor("8.8.8.8"))
        assertNull(predictor.correctionFor(""))
    }

    @Test
    fun correction_works_with_bundled_dictionary_frequencies() {
        // Во встроенном словаре частоты сжаты в шкалу 1..1000: «телефон» = 5.
        // Раньше порог 40 отбрасывал такие слова, и автозамена молчала.
        val bundled = WordPredictor(
            listOf(
                WordEntry("привет", 41),
                WordEntry("телефон", 5),
                WordEntry("хороший", 8)
            )
        )
        assertEquals("привет", bundled.correctionFor("приет"))
        assertEquals("телефон", bundled.correctionFor("телефн"))
        assertEquals("хороший", bundled.correctionFor("хорший"))
    }

    @Test
    fun correction_catches_two_swaps_in_a_word_of_six_letters() {
        val bundled = WordPredictor(listOf(WordEntry("привет", 41)))
        assertEquals("привет", bundled.correctionFor("преивт"))
    }

    @Test
    fun correction_ignores_hapax_noise() {
        val rare = WordPredictor(listOf(WordEntry("вай", 1), WordEntry("замер", 1)))
        assertNull(rare.correctionFor("вайб"))
        assertNull(rare.correctionFor("зумер"))
    }

    @Test
    fun correction_skips_rare_candidates() {
        // «привед» отличается от «привет» на одну букву, но и «привет» рядом,
        // а редкие слова-кандидаты отбрасываются порогом частоты.
        val rare = WordPredictor(listOf(WordEntry("привед", 1), WordEntry("привет", 1000)))
        assertEquals("привет", rare.correctionFor("привел"))
    }

    // --- тесты подсказок, перенесённые из SwipeDictionaryTest.kt ---

    @Test
    fun suggests_by_prefix_ordered_by_frequency() {
        assertEquals(
            listOf("привет", "природа", "приветствие"),
            WordPredictor(prefixEntries).suggest("при", 5)
        )
    }

    @Test
    fun empty_prefix_returns_nothing() {
        assertTrue(WordPredictor(prefixEntries).suggest("", 3).isEmpty())
    }

    @Test
    fun respects_limit() {
        assertEquals(1, WordPredictor(prefixEntries).suggest("пр", 1).size)
    }

    @Test
    fun suggestion_lookup_is_case_insensitive() {
        // Поиск по «WOR» находит «world», а регистр подсказки повторяет префикс.
        assertEquals(listOf("WORLD"), WordPredictor(prefixEntries).suggest("WOR", 3))
    }
}
