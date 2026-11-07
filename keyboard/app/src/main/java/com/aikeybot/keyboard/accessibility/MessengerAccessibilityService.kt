package com.aikeybot.keyboard.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.aikeybot.keyboard.data.CapturedMessage
import com.aikeybot.keyboard.data.IncomingContextRepository
import com.aikeybot.keyboard.data.SettingsManager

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
 * Захват идёт по событиям (контент/скролл/смена окна) и по таймеру раз в 4 секунды.
 */
class MessengerAccessibilityService : AccessibilityService() {

    /**
     * Обход дерева окон — это десятки-сотни binder-вызовов в чужие процессы, и раньше
     * он выполнялся на главном потоке сервиса. Сервис живёт в том же процессе, что
     * клавиатура и настройки, поэтому такой скан подвешивал ввод. Теперь обход идёт
     * в отдельном потоке, а главный поток только ставит задачи.
     */
    private var scanThread: HandlerThread? = null
    private var scanHandler: Handler? = null

    @Volatile
    private var screenWidthPx = 0

    private val powerManager: PowerManager? by lazy { getSystemService(PowerManager::class.java) }
    // Настройки читаем лениво: переключатель перехвата смотрим на каждом событии.
    private val settings: SettingsManager by lazy { SettingsManager(this) }

    private val periodicScan = object : Runnable {
        override fun run() {
            // На выключенном экране сканировать нечего — не жжём батарею и не грузим процесс.
            // Во время набора скан пропускается: его сделает догоняющая задача.
            if (powerManager?.isInteractive != false && !CapturePause.isQuietNow()) {
                scanActiveWindow()
            }
            scanHandler?.postDelayed(this, SCAN_INTERVAL_MS)
        }
    }

    // Прокрутка шлёт много событий — сканируем с небольшой задержкой, один раз.
    // Если пользователь печатает, скан переносится на конец «тихого окна».
    private val scrollScan = Runnable { runOrDeferScan() }

    /**
     * Запускает скан, но только когда пользователь перестал печатать.
     *
     * Пока идут нажатия, скан откладывается на [CapturePause.QUIET_WINDOW_MS] заново —
     * так на набор не приходится ни одного обхода окон. После паузы срабатывает один
     * «догоняющий» скан, и новые сообщения попадают в ленту.
     */
    private fun runOrDeferScan() {
        val wait = CapturePause.remainingQuietMs()
        if (wait > 0L) {
            scanHandler?.postDelayed(scrollScan, wait + DEFER_STEP_MS)
            return
        }
        scanActiveWindow()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (scanThread == null) {
            val thread = HandlerThread("AiKeyBot-a11y-scan").apply { start() }
            scanThread = thread
            scanHandler = Handler(thread.looper)
        }
        // Ширину экрана читаем один раз на главном потоке: в фоновом она не нужна.
        screenWidthPx = resources.displayMetrics.widthPixels
        // Если перехват выключен, не держим в памяти ранее прочитанное.
        if (!settings.isMessageCaptureEnabled) IncomingContextRepository.clear()
        scanHandler?.removeCallbacks(periodicScan)
        scanHandler?.post(periodicScan)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Реагируем только на события мессенджеров. Иначе каждое нажатие
        // в наших же настройках (content-changed) запускало полный обход окон
        // и настройки «дико тормозили» при вводе с любой клавиатуры.
        // Пользователь выключил перехват — не читаем переписку вообще.
        if (!settings.isMessageCaptureEnabled) return
        val eventPackage = event.packageName?.toString() ?: return
        if (eventPackage == packageName) return
        if (!MessengerApps.isMessenger(eventPackage)) return
        val handler = scanHandler ?: return
        // Сами сканы ставим в очередь фонового потока — обработчик события не блокируется.
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                // Пачка событий от одного экрана не должна превращаться в пачку сканов:
                // снимаем ещё не начатый и ставим один.
                handler.removeCallbacks(scrollScan)
                handler.post(scrollScan)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                // Пока прокручивают — история подгружается; читаем после паузы.
                handler.removeCallbacks(scrollScan)
                handler.postDelayed(scrollScan, SCROLL_SCAN_DELAY_MS)
            }
        }
    }

    private fun scanActiveWindow() {
        // Проверяем флаг и здесь: задача скана могла быть поставлена до выключения.
        if (!settings.isMessageCaptureEnabled) return
        // Пользователь печатает — не мешаем вводу, скан сделает догоняющая задача.
        if (CapturePause.isQuietNow()) return
        val roots = messengerRoots()
        if (roots.isEmpty()) return

        val centerX = screenWidthPx / 2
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
        packageName: String,
        depth: Int = 0
    ) {
        if (depth > MAX_DEPTH) return
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                // Текст может быть в text (обычный TextView) или только в
                // contentDescription (кастомная ячейка сообщения, TalkBack-описание).
                val rawText = child.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                val description = child.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                val text = rawText ?: description
                val fromDescription = rawText == null && description != null

                if (text != null) {
                    val bounds = Rect()
                    child.getBoundsInScreen(bounds)
                    if (isMessageCandidate(child, text, fromDescription, bounds)) {
                        val isIncoming = bounds.width() > 0 && bounds.left < centerX
                        out.add(Triple(text, isIncoming, packageName))
                    }
                }

                collectMessages(child, centerX, out, packageName, depth + 1)
            } finally {
                child.safeRecycle()
            }
        }
    }

    /**
     * Превращает Android-узел в плоское описание и отдаёт его чистому фильтру
     * [MessageNodeFilter] — логика покрыта unit-тестами.
     */
    private fun isMessageCandidate(
        node: AccessibilityNodeInfo,
        text: String,
        fromContentDescription: Boolean,
        bounds: Rect
    ): Boolean {
        val parent = node.parent
        return try {
            MessageNodeFilter.isMessage(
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
                    screenWidthPx = screenWidthPx,
                    fromContentDescription = fromContentDescription
                )
            )
        } finally {
            parent?.safeRecycle()
        }
    }

    private fun isInsideScrollableList(node: AccessibilityNodeInfo): Boolean {
        var current = node.parent
        var depth = 0
        try {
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
                val next = current.parent
                current.safeRecycle()
                current = next
                depth++
            }
        } finally {
            current?.safeRecycle()
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.safeRecycle() {
        try {
            recycle()
        } catch (_: IllegalStateException) {
            // Узел уже освобождён — ничего страшного.
        }
    }

    override fun onDestroy() {
        scanHandler?.removeCallbacks(periodicScan)
        scanHandler?.removeCallbacks(scrollScan)
        scanThread?.quitSafely()
        scanHandler = null
        scanThread = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    companion object {

        /** Небольшой запас поверх «тихого окна», чтобы не сканировать на границе. */
        private const val DEFER_STEP_MS = 60L
        private const val SCAN_INTERVAL_MS = 2000L
        private const val SCROLL_SCAN_DELAY_MS = 350L
        private const val MAX_DEPTH = 40
    }
}
