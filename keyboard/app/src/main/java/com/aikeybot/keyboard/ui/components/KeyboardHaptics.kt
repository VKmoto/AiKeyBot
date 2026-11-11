package com.aikeybot.keyboard.ui.components

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Короткая вибрация с силой 1..3.
 *
 * Длительность тоже меняется: на устройствах без amplitude control Android
 * игнорирует амплитуду, и без разной длины все ступени ощущались бы
 * одинаково слабыми.
 */
object KeyboardHaptics {

    fun preview(context: Context, strength: Int) {
        play(context, strength, durationMs = 40)
    }

    fun tap(context: Context, strength: Int) {
        play(context, strength, durationMs = 18)
    }

    private fun play(context: Context, strength: Int, durationMs: Long) {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!vibrator.hasVibrator()) return
        val (duration, amplitude) = when (strength.coerceIn(1, 3)) {
            1 -> durationMs to 70
            2 -> (durationMs + 12) to 150
            else -> (durationMs + 24) to 255
        }
        try {
            vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
        } catch (_: Exception) {
            // Некоторые прошивки запрещают вибрацию без системного разрешения.
        }
    }
}
