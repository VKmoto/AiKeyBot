package com.aikeybot.keyboard.data

/**
 * Состояние гармошек настроек с временем жизни.
 *
 * Пользователь раскрыл блок — это запоминается, но только на час: через час
 * гармошки снова сворачиваются к значениям по умолчанию, чтобы экран настроек
 * не открывался «раскрытым настежь» спустя дни.
 */
object SectionState {

    /** Через сколько сохранённое состояние считается устаревшим. */
    const val TTL_MS = 60L * 60L * 1000L

    /**
     * @param savedExpanded сохранённое значение
     * @param savedAt момент сохранения (0 — никогда)
     * @param now текущее время
     * @param default значение по умолчанию для этого блока
     */
    fun resolve(savedExpanded: Boolean, savedAt: Long, now: Long, default: Boolean): Boolean {
        if (savedAt <= 0L) return default
        // Метка из будущего (часы переставили) тоже считается устаревшей.
        if (now < savedAt) return default
        if (now - savedAt > TTL_MS) return default
        return savedExpanded
    }
}
