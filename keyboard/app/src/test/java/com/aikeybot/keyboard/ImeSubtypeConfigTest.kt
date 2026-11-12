package com.aikeybot.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Регрессия: один нейтральный подтип в method.xml.
 *
 * Android строит список системного выбора клавиатуры по <subtype>. Если
 * объявить ru/en/... отдельными подтипами, пользователь увидит несколько
 * строк «AiKeyBot» — именно это уже случалось. Язык должен переключать наш
 * глобус, а не системный список подтипов.
 */
class ImeSubtypeConfigTest {

    private fun methodXml(): File {
        val relatives = listOf(
            "src/main/res/xml/method.xml",
            "app/src/main/res/xml/method.xml",
            "keyboard/app/src/main/res/xml/method.xml"
        )
        val roots = generateSequence(File(".").absoluteFile) { it.parentFile }.toList()
        for (root in roots) {
            for (relative in relatives) {
                val candidate = File(root, relative)
                if (candidate.isFile) return candidate
            }
        }
        error("method.xml not found; cwd=" + System.getProperty("user.dir"))
    }

    @Test
    fun hasExactlyOneNeutralSubtype() {
        // XML uses the android: namespace; without namespace-aware parsing
        // getAttributeNS("...android", "label") returns an empty string.
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val document = factory.newDocumentBuilder().parse(methodXml())
        val subtypes = document.getElementsByTagName("subtype")
        assertEquals("system IME picker must show one AiKeyBot entry", 1L, subtypes.length.toLong())
        val subtype = subtypes.item(0) as org.w3c.dom.Element
        assertFalse(
            "locale-specific subtype creates duplicate keyboard entries",
            subtype.hasAttributeNS("http://schemas.android.com/apk/res/android", "imeSubtypeLocale")
        )
        assertTrue(
            "one subtype should use the app keyboard label",
            subtype.getAttributeNS("http://schemas.android.com/apk/res/android", "label") == "@string/keyboard_label"
        )
    }
}
