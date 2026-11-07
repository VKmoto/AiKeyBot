package com.aikeybot.keyboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Правила шаблонов клавиатуры: команды, разбор ввода, список и сохранение. */
class TemplatesTest {

    @Test
    fun normalize_command_accepts_slash_commands() {
        assertEquals("/crypto", Templates.normalizeCommand("/crypto"))
        assertEquals("/price", Templates.normalizeCommand("  /Price  "))
        assertEquals("/hello", Templates.normalizeCommand("/hello@MyBot"))
        assertEquals("/цена", Templates.normalizeCommand("/цена"))
    }

    @Test
    fun normalize_command_rejects_garbage() {
        assertNull(Templates.normalizeCommand("crypto"))
        assertNull(Templates.normalizeCommand(""))
        assertNull(Templates.normalizeCommand("/"))
        assertNull(Templates.normalizeCommand("/bad!char"))
        assertNull(Templates.normalizeCommand("/bad/char"))
        assertNull(Templates.normalizeCommand("/" + "x".repeat(40)))
    }

    @Test
    fun extract_command_finds_last_word() {
        val plain = Templates.extractCommand("/crypto")
        assertNotNull(plain)
        assertEquals("/crypto", plain!!.command)
        assertEquals(7, plain.typedLength)

        val afterText = Templates.extractCommand("курс /crypto")
        assertEquals("/crypto", afterText!!.command)
        assertEquals(7, afterText.typedLength)
    }

    @Test
    fun extract_command_counts_trailing_spaces_for_replacement() {
        val withSpaces = Templates.extractCommand("/crypto   ")!!
        assertEquals("/crypto", withSpaces.command)
        // Команда + три пробела: заменяем всё, что набрано перед курсором.
        assertEquals(10, withSpaces.typedLength)
    }

    @Test
    fun extract_command_ignores_plain_text() {
        assertNull(Templates.extractCommand("просто текст"))
        assertNull(Templates.extractCommand("   "))
        assertNull(Templates.extractCommand(""))
        assertNull(Templates.extractCommand("текст /bad!x"))
    }

    @Test
    fun builtin_crypto_is_always_first() {
        val all = Templates.all(emptyList())
        assertEquals(Templates.CRYPTO_COMMAND, all.first().command)
        assertTrue(all.first().isBuiltin)
        // Встроенных команд теперь тринадцать, и все они идут перед своими.
        assertEquals(Templates.builtin().size, all.size)
        assertTrue(all.all { it.isBuiltin })
    }

    @Test
    fun sanitize_drops_blank_duplicates_and_builtin_command() {
        val sanitized = Templates.sanitize(
            listOf(
                MessageTemplate("/hello", "Привет!"),
                MessageTemplate("/hello", "Дубль"),
                MessageTemplate("/empty", "   "),
                MessageTemplate("/crypto", "Своя попытка переопределить встроенный"),
                MessageTemplate("без слеша", "текст")
            )
        )
        assertEquals(listOf("/hello"), sanitized.map { it.command })
        assertEquals("Привет!", sanitized.first().text)
    }

    @Test
    fun upsert_adds_edits_and_renames() {
        var list = Templates.upsert(emptyList(), -1, "/hello", "Привет!", false)
        assertEquals(listOf("/hello"), list.map { it.command })
        assertEquals("Привет!", list.first().text)
        assertTrue(!list.first().isPrompt)

        list = Templates.upsert(list, 0, "/hello", "Здравствуйте!", true)
        assertEquals(1, list.size)
        assertEquals("Здравствуйте!", list[0].text)
        assertTrue(list[0].isPrompt)

        list = Templates.upsert(list, 0, "/hi", "Здравствуйте!", true)
        assertEquals(listOf("/hi"), list.map { it.command })
    }

    @Test
    fun upsert_rename_keeps_position_and_does_not_duplicate() {
        val list = listOf(
            MessageTemplate("/a", "1"),
            MessageTemplate("/b", "2"),
            MessageTemplate("/c", "3")
        )

        // Переименование в середине: позиция сохраняется, старый не остаётся.
        val renamed = Templates.upsert(list, 1, "/x", "2", false)
        assertEquals(listOf("/a", "/x", "/c"), renamed.map { it.command })

        // Переименование в уже существующую команду: дубля быть не должно.
        val merged = Templates.upsert(list, 2, "/a", "3", false)
        assertEquals(listOf("/b", "/a"), merged.map { it.command })
    }

    @Test
    fun upsert_without_rename_changes_only_text() {
        val list = listOf(MessageTemplate("/a", "1"), MessageTemplate("/b", "2"))
        val updated = Templates.upsert(list, 1, "/b", "новый текст", true)
        assertEquals(listOf("/a", "/b"), updated.map { it.command })
        assertEquals("новый текст", updated[1].text)
        assertTrue(updated[1].isPrompt)
    }

    @Test
    fun upsert_removes_template_when_text_is_cleared() {
        val list = Templates.upsert(emptyList(), -1, "/hello", "Привет!", false)
        assertEquals(emptyList<MessageTemplate>(), Templates.upsert(list, 0, "/hello", "  ", false))
    }

    @Test
    fun upsert_does_not_add_invalid_command() {
        val list = Templates.upsert(emptyList(), -1, "hello", "Привет!", false)
        assertTrue(list.isEmpty())
    }

    @Test
    fun find_is_case_insensitive_and_knows_builtin() {
        val custom = listOf(MessageTemplate("/hello", "Привет!"))
        assertEquals("/hello", Templates.find(custom, "/HELLO")?.command)
        assertEquals(Templates.CRYPTO_COMMAND, Templates.find(custom, "/Crypto")?.command)
        assertNull(Templates.find(custom, "/unknown"))
        assertNull(Templates.find(custom, "hello"))
    }

    @Test
    fun remove_deletes_only_valid_index() {
        val custom = listOf(
            MessageTemplate("/one", "1"),
            MessageTemplate("/two", "2")
        )
        assertEquals(listOf("/two"), Templates.remove(custom, 0).map { it.command })
        assertEquals(2, Templates.remove(custom, 9).size)
    }

    @Test
    fun text_is_capped_to_limit() {
        val long = "я".repeat(Templates.MAX_TEXT_LENGTH + 50)
        val list = Templates.upsert(emptyList(), -1, "/long", long, false)
        assertEquals(Templates.MAX_TEXT_LENGTH, list.first().text.length)
    }

    @Test
    fun extract_command_with_argument() {
        val typed = "/ip 8.8.8.8"
        val ip = Templates.extractCommand(typed)!!
        assertEquals("/ip", ip.command)
        assertEquals("8.8.8.8", ip.argument)
        assertEquals(typed.length, ip.typedLength)

        val country = Templates.extractCommand("/country Япония")!!
        assertEquals("/country", country.command)
        assertEquals("Япония", country.argument)

        val plain = Templates.extractCommand("/crypto")!!
        assertEquals("", plain.argument)
    }

    @Test
    fun builtin_list_has_crypto_then_fiat() {
        val builtins = Templates.builtin()
        assertEquals(13, builtins.size)
        assertEquals("/crypto", builtins[0].command)
        assertEquals("/fiat", builtins[1].command)
        assertEquals("/ip", builtins[2].command)
        assertTrue(builtins.all { it.isBuiltin })
    }

    @Test
    fun custom_template_cannot_shadow_builtin() {
        val list = Templates.upsert(emptyList(), -1, "/fiat", "свой текст", false)
        assertTrue(list.isEmpty())
    }

    @Test
    fun command_in_source_returns_argument() {
        val match = Templates.commandIn(Templates.builtin(), "смотри /country Япония")
        assertEquals("/country", match?.command)
        assertEquals("Япония", match?.argument)
    }

    @Test
    fun cyrillic_command_with_argument_is_parsed() {
        val typed = "/погода Москва"
        val match = Templates.extractCommand(typed)!!
        assertEquals("/погода", match.command)
        assertEquals("Москва", match.argument)
        assertEquals(typed.length, match.typedLength)
    }

    @Test
    fun cyrillic_command_is_found_in_source() {
        // Своя русская команда должна находиться в тексте источника.
        val custom = listOf(MessageTemplate("/цена", "Прайс"))
        val match = Templates.commandIn(custom, "клиент написал /цена Москва")
        assertEquals("/цена", match?.command)
        assertEquals("Москва", match?.argument)
    }

    @Test
    fun cyrillic_template_round_trip() {
        val list = Templates.upsert(emptyList(), -1, "/Привет", "Здравствуйте!", false)
        assertEquals(listOf("/привет"), list.map { it.command })
        assertEquals("/привет", Templates.find(list, "/ПРИВЕТ")?.command)
        assertEquals("/привет", Templates.extractCommand("/привет")?.command)
    }

    @Test
    fun is_text_too_long_detects_truncation() {
        assertTrue(!Templates.isTextTooLong("короткий текст"))
        assertTrue(!Templates.isTextTooLong("x".repeat(Templates.MAX_TEXT_LENGTH)))
        assertTrue(Templates.isTextTooLong("x".repeat(Templates.MAX_TEXT_LENGTH + 1)))
        // Пробелы по краям не считаются: текст сначала trim.
        assertTrue(!Templates.isTextTooLong("  " + "x".repeat(Templates.MAX_TEXT_LENGTH) + "  "))
    }
}
