package com.aikeybot.keyboard.accessibility

/**
 * Пакеты известных мессенджеров. Служба доступности читает экран только из них —
 * это отсекает «случайные рабочие кнопки» и меню сторонних приложений.
 *
 * Список можно расширять: добавьте package name приложения.
 */
object MessengerApps {

    private val PACKAGES = setOf(
        // Telegram
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.telegram.messenger.beta",
        // WhatsApp
        "com.whatsapp",
        "com.whatsapp.w4b",
        // VK / VK Messenger
        "com.vkontakte.android",
        "com.vk.messenger",
        // Viber
        "com.viber.voip",
        // Signal
        "org.thoughtcrime.securesms",
        // Discord
        "com.discord",
        // Instagram Direct
        "com.instagram.android",
        // Facebook Messenger
        "com.facebook.orca",
        // TamTam
        "ru.ok.tamtam",
        // Яндекс Мессенджер
        "ru.yandex.messenger",
        "com.yandex.messenger",
        // MAX (реальный пакет по AndroidManifest: ru.oneme.app)
        "ru.oneme.app",
        "ru.max",
        "com.max.messenger",
        // Google Messages / Samsung Messages
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        // Mail.ru
        "ru.mail",
        // Element (Matrix)
        "im.vector.app"
    )

    fun isMessenger(packageName: String): Boolean = PACKAGES.contains(packageName)
}