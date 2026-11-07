package com.aikeybot.keyboard.swipe

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Траектория пальца для трека свайпа: точки, отсев близких, лимит, очистка. */
class SwipeTrailStateTest {

    @Test
    fun starts_with_a_single_point() {
        val trail = SwipeTrailState()

        trail.start(Offset(10f, 20f))

        assertEquals(1, trail.points.size)
        assertEquals(Offset(10f, 20f), trail.points.first())
        assertTrue(trail.isActive)
    }

    @Test
    fun adds_moving_points() {
        val trail = SwipeTrailState()
        trail.start(Offset.Zero)
        trail.add(Offset(30f, 0f))
        trail.add(Offset(60f, 10f))

        assertEquals(3, trail.points.size)
    }

    @Test
    fun ignores_points_that_are_too_close() {
        val trail = SwipeTrailState(minStepPx = 4f)
        trail.start(Offset.Zero)
        trail.add(Offset(1f, 1f))
        trail.add(Offset(2f, 0f))

        assertEquals(1, trail.points.size)
    }

    @Test
    fun respects_the_point_limit() {
        val trail = SwipeTrailState(minStepPx = 0f, maxPoints = 5)
        trail.start(Offset.Zero)
        repeat(20) { index -> trail.add(Offset(index * 10f, 0f)) }

        assertEquals(5, trail.points.size)
    }

    @Test
    fun clear_removes_the_trail() {
        val trail = SwipeTrailState()
        trail.start(Offset.Zero)
        trail.add(Offset(20f, 0f))

        trail.clear()

        assertTrue(trail.points.isEmpty())
        assertFalse(trail.isActive)
    }
}
