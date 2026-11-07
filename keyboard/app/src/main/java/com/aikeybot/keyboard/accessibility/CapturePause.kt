package com.aikeybot.keyboard.accessibility

/**
 * «Тихое окно» набора: пока пользователь печатает, служба доступности не обходит
 * окна мессенджеров.
 *
 * Зачем: каждый символ в поле ввода мессенджера рождает событие изменения контента,
 * а за ним — полный обход дерева окна (десятки–сотни binder-вызовов в чужой процесс).
 * Пока человек печатает, это несколько сканов в секунду, и они конкурируют за CPU
 * с самой клавиатурой.
 *
 * Клавиатура отмечает каждое нажатие, служба доступности проверяет эту метку и
 * откладывает скан до конца окна. После паузы скан выполняется один раз («догоняет»
 * всё, что пришло во время набора), поэтому входящие сообщения не теряются.
 */
object CapturePause {

    /** Сколько ждать после последнего нажатия, прежде чем снова читать переписку. */
    const val QUIET_WINDOW_MS = 1200L

    // Часы подменяются в тестах: в юнит-тестах android.os.SystemClock недоступен.
    private var clock: () -> Long = { System.currentTimeMillis() }

    @Volatile
    private var lastTypingAt = 0L

    /** Клавиатура сообщает, что пользователь только что нажал клавишу. */
    fun notifyTyping() {
        lastTypingAt = clock()
    }

    /** Сколько ещё миллисекунд длится «тихое окно» (0 — можно сканировать). */
    fun remainingQuietMs(): Long {
        if (lastTypingAt == 0L) return 0L
        val elapsed = clock() - lastTypingAt
        if (elapsed >= QUIET_WINDOW_MS) return 0L
        return (QUIET_WINDOW_MS - elapsed).coerceAtLeast(0L)
    }

    /** Идёт ли набор прямо сейчас. */
    fun isQuietNow(): Boolean = remainingQuietMs() > 0L

    internal fun resetForTest() {
        lastTypingAt = 0L
        clock = { System.currentTimeMillis() }
    }

    internal fun setClockForTest(source: () -> Long) {
        clock = source
    }
}
