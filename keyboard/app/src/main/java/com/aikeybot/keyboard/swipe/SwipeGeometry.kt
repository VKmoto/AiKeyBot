package com.aikeybot.keyboard.swipe

import com.aikeybot.keyboard.model.KeyModel

/**
 * Строит геометрию клавиш (центры) из раскладки и размеров контейнера.
 * Координаты — в пикселях контейнера клавиш, их же использует движок.
 */
object SwipeGeometry {

    fun buildKeys(rows: List<List<KeyModel>>, widthPx: Float, heightPx: Float): List<SwipeKey> {
        val result = ArrayList<SwipeKey>()
        if (rows.isEmpty() || widthPx <= 0f || heightPx <= 0f) return result

        val rowHeight = heightPx / rows.size
        rows.forEachIndexed { rowIndex, row ->
            val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat()
            if (totalWeight <= 0f) return@forEachIndexed

            var cumulative = 0f
            row.forEach { key ->
                val weight = key.weight
                val centerX = (cumulative + weight / 2f) / totalWeight * widthPx
                val centerY = rowIndex * rowHeight + rowHeight / 2f
                cumulative += weight

                val text = key.primaryText
                if (text.length == 1 && text[0].isLetter()) {
                    result.add(SwipeKey(text[0].lowercaseChar(), centerX, centerY))
                }
            }
        }
        return result
    }
}