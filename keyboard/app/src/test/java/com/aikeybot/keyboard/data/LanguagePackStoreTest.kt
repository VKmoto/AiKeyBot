package com.aikeybot.keyboard.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Хранилище языковых пакетов: сохранение, проверка, удаление, разбор. */
class LanguagePackStoreTest {

    private lateinit var root: File

    private fun longPack(words: Int = 2_000): String =
        (1..words).joinToString("\n") { "wort$it $it" }

    @Before
    fun setUp() {
        root = Files.createTempDirectory("aikeybot-packs").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun saves_pack_and_lists_it_as_installed() {
        assertTrue(LanguagePackStore.save(root, "de", longPack()))

        assertTrue(LanguagePackStore.isInstalled(root, "de"))
        assertEquals(setOf("de"), LanguagePackStore.installed(root))
    }

    @Test
    fun rejects_truncated_pack() {
        assertFalse(LanguagePackStore.save(root, "de", "zu kurz"))
        assertFalse(LanguagePackStore.isInstalled(root, "de"))
    }

    @Test
    fun missing_language_is_not_installed() {
        assertFalse(LanguagePackStore.isInstalled(root, "fr"))
        assertTrue(LanguagePackStore.installed(root).isEmpty())
    }

    @Test
    fun delete_removes_pack() {
        assertTrue(LanguagePackStore.save(root, "fr", longPack()))
        assertTrue(LanguagePackStore.delete(root, "fr"))
        assertFalse(LanguagePackStore.isInstalled(root, "fr"))
    }

    @Test
    fun reinstall_replaces_previous_file() {
        assertTrue(LanguagePackStore.save(root, "es", longPack(1_000)))
        assertTrue(LanguagePackStore.save(root, "es", longPack(2_000)))

        val lines = LanguagePackStore.file(root, "es").readLines()
        assertEquals(2_000, lines.size)
    }

    @Test
    fun stores_etag_with_the_pack_and_drops_it_on_delete() {
        assertTrue(LanguagePackStore.save(root, "de", longPack(), etag = "\"abc123\""))
        assertEquals("\"abc123\"", LanguagePackStore.readEtag(root, "de"))

        assertTrue(LanguagePackStore.delete(root, "de"))
        assertNull(LanguagePackStore.readEtag(root, "de"))
    }

    @Test
    fun reinstall_updates_etag() {
        assertTrue(LanguagePackStore.save(root, "fr", longPack(1_000), etag = "v1"))
        assertTrue(LanguagePackStore.save(root, "fr", longPack(2_000), etag = "v2"))

        assertEquals("v2", LanguagePackStore.readEtag(root, "fr"))
        assertEquals(2_000, LanguagePackStore.file(root, "fr").readLines().size)
    }

    @Test
    fun parse_reads_word_and_frequency() {
        val entries = LanguagePackStore.parse("привет 100\nмир 50\n# комментарий\n\n")

        assertEquals(2, entries.size)
        assertEquals("привет", entries[0].text)
        assertEquals(100, entries[0].frequency)
        assertEquals("мир", entries[1].text)
    }
}
