package com.aikeybot.keyboard.swipe

import org.junit.Assert.assertEquals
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
