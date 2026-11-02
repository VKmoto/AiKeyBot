package com.aikeybot.keyboard.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.aikeybot.keyboard.data.IncomingContextRepository

/**
 * Опциональный сервис доступности для автоматического считывания контекста переписки в Telegram/VK.
 * Сохраняет контекст во внутренний репозиторий приложения без перезаписи пользовательского буфера обмена.
 */
class MessengerAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val pkgName = event.packageName?.toString() ?: return
        // Отслеживаем только целевые мессенджеры (Telegram, VK)
        if (pkgName.contains("telegram", ignoreCase = true) || pkgName.contains("vk", ignoreCase = true)) {
            val rootNode = rootInActiveWindow ?: return
            val lastIncomingMessage = findLastIncomingText(rootNode)
            if (!lastIncomingMessage.isNullOrBlank()) {
                // Передаем контекст безопасно через репозиторий приложения, не затирая системный буфер обмена
                IncomingContextRepository.updateContext(lastIncomingMessage)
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
