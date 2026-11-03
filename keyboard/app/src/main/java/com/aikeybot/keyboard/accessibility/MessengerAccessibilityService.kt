package com.aikeybot.keyboard.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.aikeybot.keyboard.data.CapturedMessage
import com.aikeybot.keyboard.data.IncomingContextRepository

/**
 * Сервис доступности: захват текста сообщений из ЛЮБОГО мессенджера и
 * классификация «входящее / исходящее» по позиции пузыря сообщения.
 *
 * Принцип (кросс-мессенджерный, без привязки к конкретным viewId):
 *   - входящие сообщения почти всегда выровнены по левому краю экрана,
 *   - исходящие (ваши) — по правому.
 * Сравниваем boundsInScreen.left текста с центром экрана. Это бесплатно
 * (не требует LLM) и работает в Telegram, WhatsApp, VK, Viber и т.д.
 *
 * Всё сохраняется только в IncomingContextRepository внутри процесса приложения,
 * системный буфер обмена не затрагивается, на сервер ничего не отправляется.
 */
class MessengerAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            return
        }

        val pkgName = event.packageName?.toString() ?: return
        val root = rootInActiveWindow ?: return

        // Центр экрана: граница между «входящим» (слева) и «исходящим» (справа).
        val centerX = resources.displayMetrics.widthPixels / 2

        val found = mutableListOf<Pair<String, Boolean>>() // (text, isIncoming)
        collectTextLeaves(root, centerX, found)

        found.forEach { (text, incoming) ->
            IncomingContextRepository.addMessage(
                CapturedMessage(
                    text = text,
                    appPackage = pkgName,
                    timestamp = System.currentTimeMillis(),
                    isIncoming = incoming
                )
            )
        }
    }

    /**
     * Рекурсивный обход: собираем текстовые «листы» (TextView), которые лежат внутри
     * прокручиваемого списка сообщений, и определяем их входящесть по левому краю пузыря.
     */
    private fun collectTextLeaves(
        node: AccessibilityNodeInfo,
        centerX: Int,
        out: MutableList<Pair<String, Boolean>>
    ) {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val className = child.className?.toString() ?: ""
            val text = child.text?.toString()?.trim()

            val isTextView = className.contains("TextView", ignoreCase = true)
            val isEditField = className.contains("EditText", ignoreCase = true)

            if (isTextView && !isEditField && !text.isNullOrBlank() && text.length >= 2) {
                // Брать только текст из списков сообщений (RecyclerView/ListView/ScrollView),
                // чтобы не захватывать статичные подписи интерфейса.
                if (isInsideScrollableList(child)) {
                    val bounds = Rect()
                    child.getBoundsInScreen(bounds)
                    val isIncoming = bounds.width() > 0 && bounds.left < centerX
                    out.add(text to isIncoming)
                }
            }

            collectTextLeaves(child, centerX, out)
        }
    }

    private fun isInsideScrollableList(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (current != null && depth < 20) {
            val cls = current.className?.toString() ?: ""
            if (cls.contains("RecyclerView", ignoreCase = true) ||
                cls.contains("ListView", ignoreCase = true) ||
                cls.contains("ScrollView", ignoreCase = true)
            ) {
                return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    override fun onInterrupt() {}
}