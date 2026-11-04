package com.aikeybot.keyboard.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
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
 * Захват выполняется и по событию изменения экрана, и по таймеру (раз в 2 с),
 * чтобы сообщения появлялись надёжно. Буфер полностью заменяется текущим срезом
 * экрана — предыдущие сообщения затираются новым захватом.
 */
class MessengerAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    private val periodicScan = object : Runnable {
        override fun run() {
            scanActiveWindow()
            handler.postDelayed(this, SCAN_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(periodicScan)
        handler.post(periodicScan)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            scanActiveWindow()
        }
    }

    /**
     * Считывает текущий экран и заменяет буфер захваченных сообщений.
     * Пропускает собственное приложение (саму клавиатуру) и пустые срезы.
     */
    private fun scanActiveWindow() {
        val root = rootInActiveWindow ?: return
        val pkgName = root.packageName?.toString() ?: return
        // Не читаем собственную клавиатуру — иначе в буфер попадут её кнопки.
        if (pkgName == packageName) return

        val centerX = resources.displayMetrics.widthPixels / 2
        val found = mutableListOf<Pair<String, Boolean>>() // (text, isIncoming)
        collectTextLeaves(root, centerX, found)
        if (found.isEmpty()) return

        val now = System.currentTimeMillis()
        IncomingContextRepository.setMessages(
            found.map { (text, incoming) ->
                CapturedMessage(
                    text = text,
                    appPackage = pkgName,
                    timestamp = now,
                    isIncoming = incoming
                )
            }
        )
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
                // Берём только текст из списков сообщений, чтобы не захватывать
                // статичные подписи интерфейса.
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
            // "Recycler" покрывает RecyclerView и Telegram RecyclerListView;
            // ListView/ScrollView/AbsListView — стандартные списки.
            if (cls.contains("Recycler", ignoreCase = true) ||
                cls.contains("ListView", ignoreCase = true) ||
                cls.contains("AbsListView", ignoreCase = true) ||
                cls.contains("ScrollView", ignoreCase = true)
            ) {
                return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    override fun onDestroy() {
        handler.removeCallbacks(periodicScan)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    companion object {
        private const val SCAN_INTERVAL_MS = 2000L
    }
}