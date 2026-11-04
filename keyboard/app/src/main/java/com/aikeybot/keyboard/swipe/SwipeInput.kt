package com.aikeybot.keyboard.swipe

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.awaitFirstDown
import androidx.compose.ui.input.pointer.awaitPointerEvent
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Перехватывает траекторию пальца поверх сетки клавиш.
 *
 * Работает в [PointerEventPass.Initial] и ничего не потребляет, поэтому обычные
 * нажатия по клавишам продолжают работать; свайп распознаётся только при
 * движении больше системного touch slop.
 */
fun Modifier.swipeInput(
    controller: SwipeGestureController?,
    onDecoded: ((List<String>) -> Unit)?
): Modifier {
    if (controller == null || onDecoded == null) return this

    return pointerInput(controller) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                controller.onDown(down.position.x, down.position.y)

                var moved = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                    if (!change.pressed) break

                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        moved = true
                    }
                    if (moved) controller.onMove(change.position.x, change.position.y)
                }

                if (moved) {
                    val candidates = controller.onUp()
                    if (candidates.isNotEmpty()) onDecoded(candidates)
                } else {
                    controller.onUp()
                }
            }
        }
    }
}