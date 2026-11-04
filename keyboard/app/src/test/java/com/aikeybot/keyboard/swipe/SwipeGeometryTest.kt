package com.aikeybot.keyboard.swipe

import com.aikeybot.keyboard.model.KeyModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeGeometryTest {

    @Test
    fun buildsCentersFromWeights() {
        val rows = listOf(
            listOf(KeyModel(primaryText = "a"), KeyModel(primaryText = "b")),
            listOf(KeyModel(primaryText = "c"), KeyModel(primaryText = "d"))
        )

        val keys = SwipeGeometry.buildKeys(rows, 200f, 100f)

        assertEquals(4, keys.size)
        val a = keys.first { it.code == 'a' }
        assertEquals(50f, a.centerX, 0.01f)
        assertEquals(25f, a.centerY, 0.01f)

        val b = keys.first { it.code == 'b' }
        assertEquals(150f, b.centerX, 0.01f)
    }

    @Test
    fun skipsNonLetterKeys() {
        val rows = listOf(
            listOf(
                KeyModel(primaryText = "a"),
                KeyModel(primaryText = " "),
                KeyModel(primaryText = "↵")
            )
        )

        val keys = SwipeGeometry.buildKeys(rows, 300f, 100f)

        assertEquals(1, keys.size)
        assertTrue(keys.all { it.code.isLetter() })
    }
}