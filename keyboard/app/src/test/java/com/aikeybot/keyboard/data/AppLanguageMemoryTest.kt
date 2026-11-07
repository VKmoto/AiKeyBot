package com.aikeybot.keyboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Память «приложение → язык»: строка, разбор, вытеснение старых записей. */
class AppLanguageMemoryTest {

    @Test
    fun decodes_empty_and_missing() {
        assertEquals(emptyMap<String, String>(), AppLanguageMemory.decode(null))
        assertEquals(emptyMap<String, String>(), AppLanguageMemory.decode(""))
        assertNull(AppLanguageMemory.languageFor(null, "org.telegram.messenger"))
    }

    @Test
    fun remembers_and_overwrites_language_for_app() {
        var raw = AppLanguageMemory.withEntry(null, "org.telegram.messenger", "ru")
        raw = AppLanguageMemory.withEntry(raw, "org.telegram.messenger", "de")

        assertEquals("de", AppLanguageMemory.languageFor(raw, "org.telegram.messenger"))
    }

    @Test
    fun keeps_entries_for_different_apps() {
        var raw = AppLanguageMemory.withEntry(null, "org.telegram.messenger", "ru")
        raw = AppLanguageMemory.withEntry(raw, "ru.mail.mailapp", "en")

        assertEquals("ru", AppLanguageMemory.languageFor(raw, "org.telegram.messenger"))
        assertEquals("en", AppLanguageMemory.languageFor(raw, "ru.mail.mailapp"))
    }

    @Test
    fun ignores_broken_lines() {
        val raw = "мусор\norg.telegram.messenger=ru\n=ru\nбез_точки=en\nru.mail.mailapp=english"

        val entries = AppLanguageMemory.decode(raw)

        assertEquals(mapOf("org.telegram.messenger" to "ru"), entries)
    }

    @Test
    fun drops_oldest_entries_above_the_limit() {
        var raw: String? = null
        repeat(AppLanguageMemory.MAX_ENTRIES + 5) { index ->
            raw = AppLanguageMemory.withEntry(raw, "app$index.example", "ru")
        }

        val entries = AppLanguageMemory.decode(raw)
        assertEquals(AppLanguageMemory.MAX_ENTRIES, entries.size)
        assertNull(AppLanguageMemory.languageFor(raw, "app0.example"))
        assertEquals("ru", AppLanguageMemory.languageFor(raw, "app44.example"))
    }

    @Test
    fun encode_decode_roundtrip() {
        val original = linkedMapOf("org.telegram.messenger" to "ru", "ru.mail.mailapp" to "en")

        assertEquals(original, AppLanguageMemory.decode(AppLanguageMemory.encode(original)))
    }
}
