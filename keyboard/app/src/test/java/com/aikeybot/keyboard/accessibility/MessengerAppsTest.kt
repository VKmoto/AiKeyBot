package com.aikeybot.keyboard.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerAppsTest {

    @Test
    fun recognizesKnownMessengers() {
        listOf(
            "org.telegram.messenger",
            "com.whatsapp",
            "com.vkontakte.android",
            "com.viber.voip",
            "org.thoughtcrime.securesms"
        ).forEach { assertTrue(it, MessengerApps.isMessenger(it)) }
    }

    @Test
    fun rejectsOtherApps() {
        listOf(
            "com.android.settings",
            "com.google.android.gm",
            "com.example.notes"
        ).forEach { assertFalse(it, MessengerApps.isMessenger(it)) }
    }
}
