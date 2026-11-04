package com.aikeybot.keyboard.swipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnySoftKeyboardSwipeEngineTest {

    /** Раскладываем a..z в сетку 10x3 с шагом 100px. */
    private fun keysForLetters(): List<SwipeKey> {
        val result = ArrayList<SwipeKey>()
        val letters = "abcdefghijklmnopqrstuvwxyz"
        letters.forEachIndexed { index, char ->
            val column = index % 10
            val row = index / 10
            result.add(SwipeKey(char, column * 100f, row * 100f))
        }
        return result
    }

    @Test
    fun decodesWordWhoseLettersMatchSwipePath() {
        val engine = AnySoftKeyboardSwipeEngine(keysForLetters(), minPointDistance = 1f)
        engine.setDictionary(listOf(WordEntry("abc", 10), WordEntry("xyz", 10)))

        // Свайп через центры a(0,0) -> b(100,0) -> c(200,0)
        engine.addPoint(0f, 0f)
        engine.addPoint(100f, 0f)
        engine.addPoint(200f, 0f)

        val candidates = engine.candidates(3)
        assertEquals("abc", candidates.first())
    }

    @Test
    fun returnsEmptyBeforeDictionaryLoaded() {
        val engine = AnySoftKeyboardSwipeEngine(keysForLetters())
        engine.addPoint(0f, 0f)
        engine.addPoint(100f, 0f)
        assertTrue(engine.candidates(3).isEmpty())
    }

    @Test
    fun ignoresGestureWithSinglePoint() {
        val engine = AnySoftKeyboardSwipeEngine(keysForLetters(), minPointDistance = 1f)
        engine.setDictionary(listOf(WordEntry("abc", 10)))
        engine.addPoint(0f, 0f)
        assertTrue(engine.candidates(3).isEmpty())
    }
}