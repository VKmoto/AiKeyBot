package com.aikeybot.keyboard.data

import com.aikeybot.keyboard.swipe.SwipeDictionary
import com.aikeybot.keyboard.swipe.WordEntry
import java.io.File

/**
 * Хранилище скачанных языковых пакетов (частотных словарей).
 *
 * Пакет — текстовый файл «слово частота» в формате встроенного словаря
 * (`assets/swipe/dictionary.txt`), поэтому его разбирает тот же [SwipeDictionary].
 *
 * Класс работает с обычным [File], а не с `Context`, чтобы его можно было
 * проверить юнит-тестами.
 */
object LanguagePackStore {

    /** Пакет меньше этого размера считаем битым (обрыв загрузки). */
    const val MIN_VALID_CHARS = 1_000

    /** Слишком короткий словарь бесполезен для подсказок. */
    const val MIN_VALID_WORDS = 500

    private const val EXTENSION = ".txt"
    private const val ETAG_SUFFIX = ".etag"

    fun directory(root: File): File = File(root, "language_packs")

    fun file(root: File, language: String): File = File(directory(root), "$language$EXTENSION")

    fun isInstalled(root: File, language: String): Boolean {
        val file = file(root, language)
        return file.isFile && file.length() >= MIN_VALID_CHARS
    }

    /** Установленные языки (без учёта встроенных RU/EN). */
    fun installed(root: File): Set<String> =
        directory(root).listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.name.endsWith(EXTENSION) && it.length() >= MIN_VALID_CHARS }
            ?.map { it.name.removeSuffix(EXTENSION) }
            ?.toSet()
            .orEmpty()

    /**
     * Сохраняет пакет атомарно: сначала во временный файл, потом переименование.
     * [etag] — версия с сервера, её пришлём при следующей проверке обновлений.
     */
    fun save(root: File, language: String, text: String, etag: String? = null): Boolean {
        if (text.length < MIN_VALID_CHARS) return false
        val directory = directory(root)
        if (!directory.isDirectory && !directory.mkdirs()) return false

        val target = file(root, language)
        val temp = File(directory, "$language$EXTENSION.tmp")
        return try {
            temp.writeText(text)
            if (target.exists() && !target.delete()) return false
            val renamed = temp.renameTo(target)
            if (renamed && !etag.isNullOrBlank()) etagFile(root, language).writeText(etag)
            renamed
        } catch (e: Exception) {
            temp.delete()
            false
        }
    }

    fun delete(root: File, language: String): Boolean {
        etagFile(root, language).delete()
        return file(root, language).delete()
    }

    /** Файл с ETag последней загруженной версии пакета. */
    fun etagFile(root: File, language: String): File =
        File(directory(root), "$language$EXTENSION$ETAG_SUFFIX")

    fun readEtag(root: File, language: String): String? =
        etagFile(root, language).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    /** Разбор пакета в записи словаря. */
    fun parse(text: String): List<WordEntry> = SwipeDictionary.parse(text.lineSequence())
}
