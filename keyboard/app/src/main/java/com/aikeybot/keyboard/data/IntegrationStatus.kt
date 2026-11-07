package com.aikeybot.keyboard.data

/**
 * Сравнение идентификаторов системных сервисов с нашими компонентами.
 *
 * Android отдаёт по-разному: клавиатура — «com.aikeybot.keyboard/.AiKeyBoardService»,
 * служба доступности — «com.aikeybot.keyboard/com.aikeybot.keyboard.accessibility.X».
 * Логика вынесена отдельно, чтобы проверить её без Android.
 */
object IntegrationStatus {

    /** Совпадает ли идентификатор из системы с нашим пакетом и классом. */
    fun matches(configuredId: String, packageName: String, className: String): Boolean {
        if (configuredId.isBlank() || packageName.isBlank() || className.isBlank()) return false
        val shortName = className.removePrefix("$packageName.")
        val expected = setOf(
            "$packageName/$className",
            "$packageName/.$shortName"
        )
        return expected.any { it.equals(configuredId, ignoreCase = true) }
    }

    /** Включён ли наш сервис среди идентификаторов, которые вернула система. */
    fun isEnabled(configuredIds: Collection<String>, packageName: String, className: String): Boolean =
        configuredIds.any { matches(it, packageName, className) }
}
