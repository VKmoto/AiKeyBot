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
 * Служба доступности: читает ТОЛЬКО сообщения из мессенджеров.
 *
 * Почему раньше захватывались меню и кнопки: служба сканировала любое приложение
 * и брала любой текст из любого прокручиваемого списка. Теперь есть фильтры:
 *   - только пакеты из [MessengerApps] (не сканируем чужие приложения и их меню);
 *   - только «пузыри» сообщений: TextView внутри списка, НЕ кнопка/меню
 *     (не кликабельный сам и не в кликабельном контейнере);
 *   - отбрасываем служебные подписи (таймстемпы, разделители «Сегодня/Вчера»).
 *
 * Входящее/исходящее определяется по левому краю пузыря относительно центра экрана.
 * Захват идёт по событиям (контент/скролл/смена окна) и по таймеру раз в 2 секунды.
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
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> scanActiveWindow()
        }
    }

    private fun scanActiveWindow() {
        val root = rootInActiveWindow ?: return
        val packageName = root.packageName?.toString() ?: return
        // Не читаем собственную клавиатуру и не-мессенджеры.
        if (packageName == this.packageName) return
        if (!MessengerApps.isMessenger(packageName)) return

        val centerX = resources.displayMetrics.widthPixels / 2
        val found = mutableListOf<Pair<String, Boolean>>() // (text, isIncoming)
        collectMessages(root, centerX, found)
        if (found.isEmpty()) return

        val now = System.currentTimeMillis()
        IncomingContextRepository.setMessages(
            found.map { (text, incoming) ->
                CapturedMessage(
                    text = text,
                    appPackage = packageName,
                    timestamp = now,
                    isIncoming = incoming
                )
            }
        )
    }

    private fun collectMessages(
        node: AccessibilityNodeInfo,
        centerX: Int,
        out: MutableList<Pair<String, Boolean>>
    ) {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val text = child.text?.toString()?.trim()

            if (isMessageCandidate(child, text)) {
                val bounds = Rect()
                child.getBoundsInScreen(bounds)
                val isIncoming = bounds.width() > 0 && bounds.left < centerX
                out.add(text!! to isIncoming)
            }

            collectMessages(child, centerX, out)
        }
    }

    /**
     * Проверяет, похож ли узел на сообщение, а не на пункт меню/кнопку/подпись.
     */
    private fun isMessageCandidate(node: AccessibilityNodeInfo, text: String?): Boolean {
        if (text.isNullOrBlank() || text.length < 2) return false

        val className = node.className?.toString() ?: ""
        // Только текстовые узлы; не поля ввода и не кнопки.
        if (!className.contains("TextView", ignoreCase = true)) return false
        if (className.contains("EditText", ignoreCase = true)) return false
        if (className.contains("Button", ignoreCase = true)) return false

        // Не интерактивные элементы (кнопки, чекбоксы, переключатели, кликабельные строки).
        if (node.isCheckable || node.isEditable || node.isClickable) return false
        if (hasClickableParent(node)) return false

        // Только внутри списка сообщений.
        if (!isInsideScrollableList(node)) return false

        // Служебные подписи: таймстемпы и разделители дат.
        if (isServiceLabel(text)) return false

        return true
    }

    /** Родитель-контейнер кликабельный или кнопка → это пункт меню / строка настройки, а не сообщение. */
    private fun hasClickableParent(node: AccessibilityNodeInfo): Boolean {
        val parent = node.parent ?: return false
        val parentClass = parent.className?.toString() ?: ""
        return parent.isClickable || parentClass.contains("Button", ignoreCase = true)
    }

    private fun isInsideScrollableList(node: AccessibilityNodeInfo): Boolean {
        var current = node.parent
        var depth = 0
        while (current != null && depth < 25) {
            val className = current.className?.toString() ?: ""
            // "Recycler" покрывает RecyclerView и Telegram RecyclerListView.
            if (className.contains("Recycler", ignoreCase = true) ||
                className.contains("ListView", ignoreCase = true) ||
                className.contains("AbsListView", ignoreCase = true) ||
                className.contains("ScrollView", ignoreCase = true)
            ) {
                return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun isServiceLabel(text: String): Boolean {
        // Таймстемпы: 12:34, 12.34, 12:34:56
        if (text.matches(Regex("^\\d{1,2}[:.]\\d{2}([:.]\\d{2})?$"))) return true
        val lower = text.lowercase()
        return lower == "сегодня" || lower == "вчера" ||
            lower == "today" || lower == "yesterday"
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