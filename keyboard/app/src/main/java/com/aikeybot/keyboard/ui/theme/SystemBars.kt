package com.aikeybot.keyboard.ui.theme

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Красит статус-бар и навигацию под выбранную тему (system/light/dark). */
@Composable
fun ApplySystemBars(isDark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        window.statusBarColor = (if (isDark) DarkBackground else LightBackground).toArgb()
        window.navigationBarColor = (if (isDark) DarkBackground else LightBackground).toArgb()
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }
}
