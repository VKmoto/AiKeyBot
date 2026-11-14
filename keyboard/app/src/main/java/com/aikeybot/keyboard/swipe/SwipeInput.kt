package com.aikeybot.keyboard.swipe

import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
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
    onDecoded: ((List<String>) -> Unit)?,
    trail: SwipeTrailState? = null,
    trailEnabled: () -> Boolean = { true }
): Modifier {
    if (controller == null || onDecoded == null) return this

    return pointerInput(controller, trail) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                controller.onDown(down.position.x, down.position.y)
                trail?.start(down.position)

                var moved = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                    if (!change.pressed) break

                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        moved = true
                    }
                    if (moved) controller.onMove(change.position.x, change.position.y)
                    // Трек рисуем сразу, ещё до преодоления порога: палец уже движется.
                    if (trailEnabled()) trail?.add(change.position)
                }

                if (moved) {
                    val candidates = controller.onUp()
                    // Слово вставляется сразу после этого — след убираем в том же кадре.
                    trail?.clear()
                    if (candidates.isNotEmpty()) onDecoded(candidates)
                } else {
                    controller.onUp()
                    trail?.clear()
                }
            }
        }
    }
}