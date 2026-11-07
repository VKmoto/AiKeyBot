package com.aikeybot.keyboard.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Гармошки: состояние живёт час, потом сбрасывается к значению по умолчанию. */
class SectionStateTest {

    private val now = 1_700_000_000_000L

    @Test
    fun never_saved_returns_default() {
        assertTrue(SectionState.resolve(true, 0L, now, default = true))
        assertFalse(SectionState.resolve(true, 0L, now, default = false))
    }

    @Test
    fun fresh_state_is_used() {
        assertTrue(SectionState.resolve(true, now - 5 * 60_000L, now, default = false))
        assertFalse(SectionState.resolve(false, now - 5 * 60_000L, now, default = true))
    }

    @Test
    fun state_older_than_an_hour_falls_back_to_default() {
        val stale = now - SectionState.TTL_MS - 1
        assertFalse(SectionState.resolve(true, stale, now, default = false))
        assertTrue(SectionState.resolve(false, stale, now, default = true))
    }

    @Test
    fun exactly_an_hour_is_still_valid() {
        val edge = now - SectionState.TTL_MS
        assertTrue(SectionState.resolve(true, edge, now, default = false))
    }

    @Test
    fun timestamp_from_the_future_is_ignored() {
        assertFalse(SectionState.resolve(true, now + 60_000L, now, default = false))
    }
}
