package com.aikeybot.keyboard.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SystemLanguageImportTest {

    private val supported = setOf("ru", "en", "de", "fr", "es", "it", "pt", "pl", "tr", "uk")
    private val fallback = setOf("ru", "en")

    @Test
    fun keepsSupportedLanguagesInSystemOrder() {
        val selected = SystemLanguageImport.select(
            listOf("ru-RU", "de-DE", "zh-CN", "en-US"),
            supported,
            fallback
        )
        assertEquals(listOf("ru", "de", "en"), selected.toList())
    }

    @Test
    fun deduplicatesRepeatedLocales() {
        val selected = SystemLanguageImport.select(
            listOf("de-DE", "de-AT", "fr-FR"),
            supported,
            fallback
        )
        assertEquals(listOf("de", "fr"), selected.toList())
    }

    @Test
    fun fallsBackWhenNoSystemLanguageIsSupported() {
        val selected = SystemLanguageImport.select(
            listOf("zh-CN", "ja-JP"),
            supported,
            fallback
        )
        assertEquals(fallback, selected)
    }
}
