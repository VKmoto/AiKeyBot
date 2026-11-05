package com.aikeybot.keyboard.accessibility

import org.junit.Assert.assertEquals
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
        screenWidthPx: Int = 1080,
        fromContentDescription: Boolean = false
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
        screenWidthPx = screenWidthPx,
        fromContentDescription = fromContentDescription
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
    fun rejectsInlineButton() {
        // Кликабельный TextView внутри кликабельного контейнера — инлайн-кнопка.
        assertFalse(MessageNodeFilter.isMessage(node(isClickable = true, parentClickable = true)))
    }

    @Test
    fun acceptsMessageTextWithClickableBubble() {
        // Пузырь может быть кликабельным, но текст сообщения — нет.
        assertTrue(MessageNodeFilter.isMessage(node(parentClickable = true)))
        assertTrue(MessageNodeFilter.isMessage(node(isClickable = true)))
    }

    @Test
    fun acceptsCustomCellWithContentDescription() {
        // Telegram/MAX отдают текст сообщения в contentDescription кастомной ячейки.
        assertTrue(
            MessageNodeFilter.isMessage(
                node(
                    className = "org.telegram.ui.Cells.ChatMessageCell",
                    fromContentDescription = true
                )
            )
        )
    }

    @Test
    fun rejectsNonTextViewWithoutContentDescription() {
        assertFalse(
            MessageNodeFilter.isMessage(
                node(className = "android.widget.FrameLayout", fromContentDescription = false)
            )
        )
    }

    @Test
    fun rejectsUnreadSeparator() {
        assertFalse(MessageNodeFilter.isMessage(node(text = "Непрочитанные сообщения")))
    }

    @Test
    fun stripsReplyPrefix() {
        assertEquals("Привет", MessageNodeFilter.cleanText("Ответить, Привет"))
        assertEquals("Привет", MessageNodeFilter.cleanText("Reply, Привет"))
        assertEquals("Привет", MessageNodeFilter.cleanText("  Привет  "))
    }

    @Test
    fun acceptsFullWidthBubbleText() {
        // Текст сообщения может занимать всю ширину — это нормально.
        assertTrue(MessageNodeFilter.isMessage(node(widthPx = 1080, screenWidthPx = 1080)))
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
