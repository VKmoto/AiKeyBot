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

    // Прокрутка шлёт много событий — сканируем с небольшой задержкой, один раз.
    private val scrollScan = Runnable { scanActiveWindow() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(periodicScan)
        handler.post(periodicScan)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> scanActiveWindow()
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                // Пока прокручивают — история подгружается; читаем после паузы.
                handler.removeCallbacks(scrollScan)
                handler.postDelayed(scrollScan, SCROLL_SCAN_DELAY_MS)
            }
        }
    }

    private fun scanActiveWindow() {
        val roots = messengerRoots()
        if (roots.isEmpty()) return

        val centerX = resources.displayMetrics.widthPixels / 2
        val found = mutableListOf<Triple<String, Boolean, String>>() // (text, isIncoming, pkg)
        for ((root, packageName) in roots) {
            collectMessages(root, centerX, found, packageName)
        }
        if (found.isEmpty()) return

        val now = System.currentTimeMillis()
        IncomingContextRepository.setMessages(
            found.map { (text, incoming, pkg) ->
                CapturedMessage(
                    text = text,
                    appPackage = pkg,
                    timestamp = now,
                    isIncoming = incoming
                )
            }
        )
    }

    /**
     * Корни окон мессенджеров. Пока клавиатура открыта, активным окном может быть
     * сама клавиатура — поэтому перебираем ВСЕ окна приложений, а не только активное.
     */
    private fun messengerRoots(): List<Pair<AccessibilityNodeInfo, String>> {
        val result = mutableListOf<Pair<AccessibilityNodeInfo, String>>()
        val seen = mutableSetOf<String>()

        // Все окна (не только TYPE_APPLICATION): на разных прошивках мессенджер
        // может оказаться в окне другого типа, а root доступен и у фонового окна.
        for (window in windows) {
            val root = window.root ?: continue
            val packageName = root.packageName?.toString() ?: continue
            if (packageName == this.packageName) continue
            if (!MessengerApps.isMessenger(packageName)) continue
            if (seen.add(packageName)) result.add(root to packageName)
        }

        // Дополнительно активное окно — иногда его нет в списке windows.
        val active = rootInActiveWindow
        val activePackage = active?.packageName?.toString()
        if (active != null && activePackage != null &&
            activePackage != this.packageName &&
            MessengerApps.isMessenger(activePackage) &&
            seen.add(activePackage)
        ) {
            result.add(active to activePackage)
        }
        return result
    }

    private fun collectMessages(
        node: AccessibilityNodeInfo,
        centerX: Int,
        out: MutableList<Triple<String, Boolean, String>>,
        packageName: String
    ) {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            // Текст может быть в text (обычный TextView) или только в
            // contentDescription (кастомная ячейка сообщения, TalkBack-описание).
            val rawText = child.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val description = child.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val text = (rawText ?: description)?.let { MessageNodeFilter.cleanText(it) }
            val fromDescription = rawText == null && description != null

            if (isMessageCandidate(child, text, fromDescription)) {
                val bounds = Rect()
                child.getBoundsInScreen(bounds)
                val isIncoming = bounds.width() > 0 && bounds.left < centerX
                out.add(Triple(text!!, isIncoming, packageName))
            }

            collectMessages(child, centerX, out, packageName)
        }
    }

    /**
     * Превращает Android-узел в плоское описание и отдаёт его чистому фильтру
     * [MessageNodeFilter] — логика покрыта unit-тестами.
     */
    private fun isMessageCandidate(
        node: AccessibilityNodeInfo,
        text: String?,
        fromContentDescription: Boolean
    ): Boolean {
        val parent = node.parent
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return MessageNodeFilter.isMessage(
            MessageNode(
                className = node.className?.toString() ?: "",
                text = text,
                isClickable = node.isClickable,
                isCheckable = node.isCheckable,
                isEditable = node.isEditable,
                parentClickable = parent?.isClickable == true,
                parentClassName = parent?.className?.toString() ?: "",
                insideScrollableList = isInsideScrollableList(node),
                widthPx = bounds.width(),
                screenWidthPx = resources.displayMetrics.widthPixels,
                fromContentDescription = fromContentDescription
            )
        )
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

    override fun onDestroy() {
        handler.removeCallbacks(periodicScan)
        handler.removeCallbacks(scrollScan)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    companion object {
        private const val SCAN_INTERVAL_MS = 2000L
        private const val SCROLL_SCAN_DELAY_MS = 350L
    }
}