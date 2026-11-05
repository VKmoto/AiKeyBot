package com.aikeybot.keyboard.swipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeGestureControllerTest {

    private class FakeEngine : SwipeTypingEngine {
        val points = mutableListOf<Pair<Float, Float>>()

        override fun setDictionary(words: List<WordEntry>) = Unit
        override fun addPoint(x: Float, y: Float): Boolean {
            points.add(x to y)
            return true
        }
        override fun clearGesture() {
            points.clear()
        }
        override fun candidates(max: Int): List<String> =
            if (points.size >= 3) listOf("слово") else emptyList()
        override fun isReady(): Boolean = true
    }

    @Test
    fun tapWithJitterDoesNotDecode() {
        val controller = SwipeGestureController(
            engine = FakeEngine(),
            minPoints = 3,
            minTotalDistancePx = 100f
        )
        controller.onDown(0f, 0f)
        controller.onMove(10f, 0f)
        controller.onMove(20f, 0f)

        assertTrue(controller.onUp().isEmpty())
    }

    @Test
    fun longPathDecodes() {
        val controller = SwipeGestureController(
            engine = FakeEngine(),
            minPoints = 3,
            minTotalDistancePx = 50f
        )
        controller.onDown(0f, 0f)
        controller.onMove(40f, 0f)
        controller.onMove(80f, 0f)

        assertEquals(listOf("слово"), controller.onUp())
    }

    @Test
    fun canStartFalseBlocksSwipe() {
        val engine = FakeEngine()
        val controller = SwipeGestureController(
            engine = engine,
            canStart = { false }
        )
        controller.onDown(0f, 0f)
        controller.onMove(40f, 0f)
        controller.onMove(80f, 0f)

        assertTrue(controller.onUp().isEmpty())
        assertTrue(engine.points.isEmpty())
    }
}
