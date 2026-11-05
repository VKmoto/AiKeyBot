package com.aikeybot.keyboard.swipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeDictionaryTest {

    @Test
    fun parsesWordAndFrequency() {
        val entries = SwipeDictionary.parse(sequenceOf("привет 100", "мир"))
        assertEquals(2, entries.size)
        assertEquals("привет", entries[0].text)
        assertEquals(100, entries[0].frequency)
        assertEquals("мир", entries[1].text)
        assertEquals(0, entries[1].frequency)
    }

    @Test
    fun skipsCommentsAndBlankLines() {
        val entries = SwipeDictionary.parse(sequenceOf("# comment", "", "  ", "да 5"))
        assertEquals(1, entries.size)
        assertEquals("да", entries[0].text)
    }

    @Test
    fun treatsInvalidFrequencyAsZero() {
        val entries = SwipeDictionary.parse(sequenceOf("слово abc"))
        assertEquals(1, entries.size)
        assertEquals(0, entries[0].frequency)
    }
}

class WordPredictorTest {

    private val entries = listOf(
        WordEntry("привет", 100),
        WordEntry("приветствие", 10),
        WordEntry("природа", 50),
        WordEntry("мир", 80),
        WordEntry("world", 70)
    )

    @Test
    fun suggestsByPrefixOrderedByFrequency() {
        val predictor = WordPredictor(entries)
        assertEquals(
            listOf("привет", "природа", "приветствие"),
            predictor.suggest("при", 5)
        )
    }

    @Test
    fun emptyPrefixReturnsNothing() {
        assertTrue(WordPredictor(entries).suggest("", 3).isEmpty())
    }

    @Test
    fun respectsLimit() {
        assertEquals(1, WordPredictor(entries).suggest("пр", 1).size)
    }

    @Test
    fun isCaseInsensitive() {
        assertEquals(listOf("world"), WordPredictor(entries).suggest("WOR", 3))
    }
}
