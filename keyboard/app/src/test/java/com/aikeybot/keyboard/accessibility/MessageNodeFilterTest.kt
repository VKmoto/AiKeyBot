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
        insideScrollableList: Boolean = true
    ) = MessageNode(
        className = className,
        text = text,
        isClickable = isClickable,
        isCheckable = isCheckable,
        isEditable = isEditable,
        parentClickable = parentClickable,
        parentClassName = parentClassName,
        insideScrollableList = insideScrollableList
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
    fun rejectsClickableNode() {
        assertFalse(MessageNodeFilter.isMessage(node(isClickable = true)))
    }

    @Test
    fun rejectsNodeInsideClickableMenuRow() {
        assertFalse(MessageNodeFilter.isMessage(node(parentClickable = true)))
        assertFalse(MessageNodeFilter.isMessage(node(parentClassName = "android.widget.Button")))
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
