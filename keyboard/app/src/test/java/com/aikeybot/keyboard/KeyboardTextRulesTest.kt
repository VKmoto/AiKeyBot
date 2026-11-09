package com.aikeybot.keyboard

import com.aikeybot.keyboard.model.KeyboardTextRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardTextRulesTest {

    @Test
    fun `начало поля и конец предложения включают автозаглавную`() {
        assertTrue(KeyboardTextRules.isAutoCapContext(""))
        assertTrue(KeyboardTextRules.isAutoCapContext("Привет. "))
        assertTrue(KeyboardTextRules.isAutoCapContext("Конец!"))
    }

    @Test
    fun `внутри URL после точки автозаглавная выключена`() {
        assertFalse(KeyboardTextRules.isAutoCapContext("https://aikeybot."))
        assertFalse(KeyboardTextRules.isAutoCapContext("www.aikeybot."))
        assertFalse(KeyboardTextRules.isAutoCapContext("aikeybot.ru/le"))
    }

    @Test
    fun `внутри email после точки автозаглавная выключена`() {
        assertFalse(KeyboardTextRules.isAutoCapContext("user@mail."))
        assertFalse(KeyboardTextRules.isAutoCapContext("mail.example."))
    }

    @Test
    fun `обычный русский текст не считается доменом`() {
        assertTrue(KeyboardTextRules.isAutoCapContext("Конец."))
        assertTrue(KeyboardTextRules.isAutoCapContext("Привет, мир. "))
    }
}
