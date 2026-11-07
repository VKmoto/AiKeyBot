package com.aikeybot.keyboard.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test

/** «Тихое окно»: пока печатают, служба доступности не сканирует. */
class CapturePauseTest {

    private var now = 1_000L

    @Before
    fun setUp() {
        CapturePause.resetForTest()
        CapturePause.setClockForTest { now }
    }

    @After
    fun tearDown() {
        CapturePause.resetForTest()
    }

    @Test
    fun no_typing_means_scan_is_allowed() {
        assertFalse(CapturePause.isQuietNow())
        assertEquals(0L, CapturePause.remainingQuietMs())
    }

    @Test
    fun typing_blocks_scan_for_the_quiet_window() {
        CapturePause.notifyTyping()
        assertTrue(CapturePause.isQuietNow())
        assertEquals(CapturePause.QUIET_WINDOW_MS, CapturePause.remainingQuietMs())

        now += 500
        assertEquals(CapturePause.QUIET_WINDOW_MS - 500, CapturePause.remainingQuietMs())

        now += CapturePause.QUIET_WINDOW_MS
        assertFalse(CapturePause.isQuietNow())
    }

    @Test
    fun each_keystroke_restarts_the_window() {
        CapturePause.notifyTyping()
        now += 1_000
        CapturePause.notifyTyping() // новое нажатие
        assertEquals(CapturePause.QUIET_WINDOW_MS, CapturePause.remainingQuietMs())
    }
}
