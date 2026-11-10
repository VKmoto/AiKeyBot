package com.aikeybot.keyboard.data

import android.content.Context
import java.io.File

/**
 * Счётчик набранных символов, который переживает обновления, но обнуляется
 * при переустановке.
 *
 * Число хранится в `noBackupFilesDir`: Android не включает этот каталог в auto
 * backup, а при удалении приложения стирает его вместе с данными — поэтому
 * переустановка честно обнуляет счётчик.
 *
 * Запись на диск — не на каждое нажатие: цифра копится в памяти и сбрасывается
 * раз в 100 символов, при завершении ввода и при уничтожении сервиса.
 */
object TypedCharacterStore {

    private const val FILE_NAME = "typed_chars.txt"
    private const val FLUSH_EVERY = 100

    private var cached: Long? = null
    private var dirty = false

    private fun file(context: Context): File = File(context.noBackupFilesDir, FILE_NAME)

    private fun readFile(context: Context): Long =
        try {
            file(context).readText().trim().toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        }

    @Synchronized
    fun read(context: Context): Long {
        val current = cached ?: readFile(context).also { cached = it }
        return current
    }

    @Synchronized
    fun add(context: Context, count: Int): Long {
        if (count <= 0) return read(context)
        val next = read(context) + count
        cached = next
        dirty = true
        if (next % FLUSH_EVERY == 0L) flushLocked(context)
        return next
    }

    /** Сбрасывает накопленное на диск (вызывается при завершении ввода/сервиса). */
    @Synchronized
    fun flush(context: Context) {
        flushLocked(context)
    }

    private fun flushLocked(context: Context) {
        if (!dirty) return
        val value = cached ?: return
        try {
            file(context).writeText(value.toString())
            dirty = false
        } catch (_: Exception) {
            // Счётчик не должен ломать ввод, даже если диск недоступен.
        }
    }

    @Synchronized
    fun reset(context: Context) {
        cached = 0L
        dirty = false
        try {
            file(context).delete()
        } catch (_: Exception) {
            // ignore
        }
    }
}
