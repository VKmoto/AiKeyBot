package com.aikeybot.keyboard.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Опциональный сервис доступности для автоматического считывания последнего
 * входящего сообщения в Telegram без необходимости ручного копирования в буфер обмена.
 */
class MessengerAccessibilityService : AccessibilityService() {

    private lateinit var clipboardManager: ClipboardManager

    override fun onServiceConnected() {
        super.onServiceConnected()
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val pkgName = event.packageName?.toString() ?: return
        // Отслеживаем только мессенджеры (Telegram, VK)
        if (pkgName.contains("telegram", ignoreCase = true) || pkgName.contains("vk", ignoreCase = true)) {
            val rootNode = rootInActiveWindow ?: return
            val lastIncomingMessage = findLastIncomingText(rootNode)
            if (!lastIncomingMessage.isNullOrBlank()) {
                // Мягко обновляем буфер обмена с меткой "incoming_chat"
                try {
                    val clip = ClipData.newPlainText("incoming_chat", lastIncomingMessage)
                    clipboardManager.setPrimaryClip(clip)
                } catch (_: Exception) {}
            }
        }
    }

    private fun findLastIncomingText(node: AccessibilityNodeInfo): String? {
        // Поиск текстовых нод сообщений
        for (i in node.childCount - 1 downTo 0) {
            val child = node.getChild(i) ?: continue
            val text = child.text?.toString()
            if (!text.isNullOrBlank() && text.length > 5) {
                return text
            }
            val nested = findLastIncomingText(child)
            if (!nested.isNullOrBlank()) return nested
        }
        return null
    }

    override fun onInterrupt() {}
}
