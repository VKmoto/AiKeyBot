package com.aikeybot.keyboard.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сравнение идентификаторов системных сервисов с нашими компонентами. */
class IntegrationStatusTest {

    private val pkg = "com.aikeybot.keyboard"
    private val imeClass = "com.aikeybot.keyboard.AiKeyBoardService"
    private val a11yClass = "com.aikeybot.keyboard.accessibility.MessengerAccessibilityService"

    @Test
    fun ime_id_with_short_service_name_matches() {
        assertTrue(IntegrationStatus.matches("$pkg/.AiKeyBoardService", pkg, imeClass))
    }

    @Test
    fun ime_id_with_full_class_name_matches() {
        assertTrue(IntegrationStatus.matches("$pkg/$imeClass", pkg, imeClass))
    }

    @Test
    fun accessibility_id_matches() {
        assertTrue(IntegrationStatus.matches("$pkg/$a11yClass", pkg, a11yClass))
    }

    @Test
    fun other_keyboards_do_not_match() {
        assertFalse(IntegrationStatus.matches("com.google.android.inputmethod.latin/.LatinIME", pkg, imeClass))
        assertFalse(IntegrationStatus.isEnabled(emptyList(), pkg, imeClass))
    }

    @Test
    fun is_enabled_scans_all_entries() {
        val ids = listOf(
            "com.google.android.inputmethod.latin/.LatinIME",
            "$pkg/$a11yClass"
        )
        assertTrue(IntegrationStatus.isEnabled(ids, pkg, a11yClass))
        assertFalse(IntegrationStatus.isEnabled(ids, pkg, imeClass))
    }

    @Test
    fun blank_values_are_ignored() {
        assertFalse(IntegrationStatus.matches("", pkg, imeClass))
        assertFalse(IntegrationStatus.matches("$pkg/.AiKeyBoardService", "", imeClass))
    }
}
