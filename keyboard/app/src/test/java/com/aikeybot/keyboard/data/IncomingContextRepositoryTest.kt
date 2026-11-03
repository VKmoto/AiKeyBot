package com.aikeybot.keyboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingContextRepositoryTest {

    @Test
    fun addMessage_stores_and_reads_incoming_only() {
        IncomingContextRepository.clear()
        IncomingContextRepository.addMessage(CapturedMessage("Привет, клиент!", "org.telegram.messenger", 1L, true))
        IncomingContextRepository.addMessage(CapturedMessage("моё сообщение", "org.telegram.messenger", 2L, false))
        assertEquals(listOf("Привет, клиент!"), IncomingContextRepository.incomingTexts())
    }

    @Test
    fun addMessage_dedups_identical_text() {
        IncomingContextRepository.clear()
        IncomingContextRepository.addMessage(CapturedMessage("да", "pkg", 1L, true))
        IncomingContextRepository.addMessage(CapturedMessage("да", "pkg", 2L, true))
        assertEquals(1, IncomingContextRepository.messages.value.size)
    }

    @Test
    fun addMessage_ignores_blank_and_short() {
        IncomingContextRepository.clear()
        IncomingContextRepository.addMessage(CapturedMessage("  ", "pkg", 1L, true))
        IncomingContextRepository.addMessage(CapturedMessage("a", "pkg", 2L, true))
        assertTrue(IncomingContextRepository.messages.value.isEmpty())
    }

    @Test
    fun clear_resets_value() {
        IncomingContextRepository.clear()
        IncomingContextRepository.addMessage(CapturedMessage("текст", "pkg", 1L, true))
        IncomingContextRepository.clear()
        assertTrue(IncomingContextRepository.messages.value.isEmpty())
    }
}