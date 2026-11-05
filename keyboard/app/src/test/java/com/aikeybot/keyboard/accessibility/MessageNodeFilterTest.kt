package com.aikeybot.keyboard.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageNodeFilterTest {

    private fun node(
        className: String = "android.widget.TextView",
        text: String? = "Привет",
        isClickable: Boolean = false,
        isCheckable: Boolean = false,
        isEditable: Boolean = false,
        parentClickable: Boolean = false,
        parentClassName: String = "android.widget.LinearLayout",
        insideScrollableList: Boolean = true,
        widthPx: Int = 300,
        screenWidthPx: Int = 1080
    ) = MessageNode(
        className = className,
        text = text,
        isClickable = isClickable,
        isCheckable = isCheckable,
        isEditable = isEditable,
        parentClickable = parentClickable,
        parentClassName = parentClassName,
        insideScrollableList = insideScrollableList,
        widthPx = widthPx,
        screenWidthPx = screenWidthPx
    )

    @Test
    fun acceptsPlainBubbleText() {
        assertTrue(MessageNodeFilter.isMessage(node()))
    }

    @Test
    fun rejectsButtonClasses() {
        assertFalse(MessageNodeFilter.isMessage(node(className = "android.widget.Button")))
        assertFalse(MessageNodeFilter.isMessage(node(className = "android.widget.ImageButton")))
    }

    @Test
    fun acceptsClickableBubble() {
        // Пузыри в мессенджерах часто кликабельны — это не повод их отбрасывать.
        assertTrue(MessageNodeFilter.isMessage(node(isClickable = true)))
        assertTrue(MessageNodeFilter.isMessage(node(parentClickable = true)))
    }

    @Test
    fun rejectsFullWidthMenuRow() {
        // Строка меню во всю ширину — не сообщение; пузырь уже экрана.
        assertFalse(MessageNodeFilter.isMessage(node(widthPx = 1080, screenWidthPx = 1080)))
        assertFalse(MessageNodeFilter.isMessage(node(widthPx = 1020, screenWidthPx = 1080)))
        assertTrue(MessageNodeFilter.isMessage(node(widthPx = 700, screenWidthPx = 1080)))
    }

    @Test
    fun rejectsNodeOutsideScrollableList() {
        assertFalse(MessageNodeFilter.isMessage(node(insideScrollableList = false)))
    }

    @Test
    fun rejectsEditTextAndCheckable() {
        assertFalse(MessageNodeFilter.isMessage(node(className = "android.widget.EditText")))
        assertFalse(MessageNodeFilter.isMessage(node(isCheckable = true)))
    }

    @Test
    fun rejectsTimestampsAndDateSeparators() {
        assertTrue(MessageNodeFilter.isServiceLabel("12:34"))
        assertTrue(MessageNodeFilter.isServiceLabel("Сегодня"))
        assertTrue(MessageNodeFilter.isServiceLabel("вчера"))
        assertFalse(MessageNodeFilter.isServiceLabel("да"))
        assertFalse(MessageNodeFilter.isMessage(node(text = "12:34")))
        assertFalse(MessageNodeFilter.isMessage(node(text = "Сегодня")))
    }

    @Test
    fun rejectsBlankAndShortText() {
        assertFalse(MessageNodeFilter.isMessage(node(text = null)))
        assertFalse(MessageNodeFilter.isMessage(node(text = "  ")))
        assertFalse(MessageNodeFilter.isMessage(node(text = "a")))
    }
}
