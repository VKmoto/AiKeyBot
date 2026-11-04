package com.aikeybot.keyboard.swipe

import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Движок свайп-набора — порт алгоритма AnySoftKeyboard (Apache-2.0,
 * https://github.com/AnySoftKeyboard/AnySoftKeyboard, `GestureTypingDetector`).
 *
 * Идея: для каждого слова один раз предвычисляется «путь» из центров клавиш его букв.
 * Жест сравнивается с путями слов по сумме расстояний между углами (с учётом направления),
 * плюс штрафы за неточное попадание в первую/последнюю клавишу и бонус за частоту слова.
 *
 * Реализация не зависит от Android/Compose и покрыта юнит-тестами.
 */
class AnySoftKeyboardSwipeEngine(
    private val keys: List<SwipeKey>,
    private val frequencyFactor: Double = 1e-7,
    private val maxSuggestions: Int = 3,
    private val minPointDistance: Float = 8f,
    private val startKeyProximityThreshold: Float = 120f
) : SwipeTypingEngine {

    private val keysByChar: Map<Char, SwipeKey> =
        keys.associateBy { it.code.lowercaseChar() }

    private data class PreparedWord(val text: String, val frequency: Int, val path: ShortArray)

    private var entries: List<PreparedWord> = emptyList()
    private val wordsByStartKey = HashMap<Char, MutableList<Int>>()
    private var ready = false

    private val gestureXs = IntArray(MAX_GESTURE_LENGTH)
    private val gestureYs = IntArray(MAX_GESTURE_LENGTH)
    private var gestureSize = 0

    private val minPointDistanceSq = (minPointDistance * minPointDistance).toInt()
    private val startKeyProximitySq = startKeyProximityThreshold * startKeyProximityThreshold

    override fun isReady(): Boolean = ready

    override fun clearGesture() {
        gestureSize = 0
    }

    override fun setDictionary(words: List<WordEntry>) {
        val built = ArrayList<PreparedWord>()
        wordsByStartKey.clear()

        for (word in words) {
            val path = generatePath(word.text)
            if (path.size < 4) continue

            val firstKey = word.text.firstOrNull { keysByChar.containsKey(it.lowercaseChar()) }
                ?.lowercaseChar() ?: continue

            val index = built.size
            built.add(PreparedWord(word.text, word.frequency, path))
            wordsByStartKey.getOrPut(firstKey) { mutableListOf() }.add(index)
        }

        entries = built
        ready = built.isNotEmpty()
    }

    override fun addPoint(x: Float, y: Float): Boolean {
        if (!ready) return false
        val ix = x.toInt()
        val iy = y.toInt()

        if (gestureSize > 0) {
            val dx = gestureXs[gestureSize - 1] - ix
            val dy = gestureYs[gestureSize - 1] - iy
            if (dx * dx + dy * dy <= minPointDistanceSq) return false
        }
        if (gestureSize >= MAX_GESTURE_LENGTH) return false

        gestureXs[gestureSize] = ix
        gestureYs[gestureSize] = iy
        gestureSize++
        return true
    }

    override fun candidates(max: Int): List<String> {
        if (!ready || gestureSize < 2) return emptyList()

        val corners = buildCorners(gestureXs, gestureYs, gestureSize)
        if (corners.size < 4) return emptyList()

        val startX = corners[0].toFloat()
        val startY = corners[1].toFloat()
        val endX = corners[corners.size - 2].toFloat()
        val endY = corners[corners.size - 1].toFloat()

        val startKey = keys.minByOrNull { it.squaredDistanceFrom(startX, startY) }
        val limit = max.coerceAtLeast(1)
        val scores = ArrayList<Pair<String, Double>>()

        for (key in keys) {
            val distanceSq = key.squaredDistanceFrom(startX, startY)
            if (distanceSq > startKeyProximitySq) continue

            val indices = wordsByStartKey[key.code] ?: continue
            val proximityPenalty =
                if (key == startKey) 0.0 else distanceSq.toDouble() * PROXIMITY_PENALTY_FACTOR

            for (index in indices) {
                val prepared = entries[index]
                val lastChar = prepared.text.lastOrNull()?.lowercaseChar() ?: continue
                val endKey = keysByChar[lastChar]

                var endPenalty = 0.0
                if (endKey != null) {
                    val endDistanceSq = endKey.squaredDistanceFrom(endX, endY)
                    if (endDistanceSq > startKeyProximitySq * END_DIST_THRESHOLD_MULTIPLIER) continue
                    endPenalty = endDistanceSq.toDouble() * END_PROXIMITY_PENALTY_FACTOR
                }

                val failFastThreshold =
                    if (scores.size >= limit) scores.minOf { it.second } else MINIMUM_DISTANCE_FILTER

                val distance = calculateDistanceBetweenUserPathAndWord(
                    corners, prepared.path, failFastThreshold
                )
                if (distance > MINIMUM_DISTANCE_FILTER) continue

                val weight =
                    distance - frequencyFactor * prepared.frequency + proximityPenalty + endPenalty
                scores.add(prepared.text to weight)
            }
        }

        return scores.sortedBy { it.second }.take(limit).map { it.first }
    }

    // ---------------------------------------------------------------
    // Построение путей слов
    // ---------------------------------------------------------------

    private fun generatePath(word: String): ShortArray {
        val points = ArrayList<Float>()
        var lastChar = '\u0000'

        for (ch in word) {
            val lower = ch.lowercaseChar()
            if (lower == lastChar) continue
            val key = keysByChar[lower] ?: continue
            lastChar = lower
            points.add(key.centerX)
            points.add(key.centerY)
        }

        if (points.size < 4) return ShortArray(0)
        return buildCornersFromPoints(points)
    }

    private fun buildCorners(xs: IntArray, ys: IntArray, size: Int): ShortArray {
        if (size == 0) return ShortArray(0)
        val points = ArrayList<Float>(size * 2)
        for (i in 0 until size) {
            points.add(xs[i].toFloat())
            points.add(ys[i].toFloat())
        }
        return buildCornersFromPoints(points)
    }

    private fun buildCornersFromPoints(points: List<Float>): ShortArray {
        val count = points.size / 2
        if (count == 0) return ShortArray(0)

        val indices = ArrayList<Int>()
        indices.add(0)
        for (i in 1 until count - 1) {
            if (hasEnoughCurvature(points, i)) indices.add(i)
        }
        if (count > 1) indices.add(count - 1)

        val result = ShortArray(indices.size * 2)
        var out = 0
        for (i in indices) {
            result[out] = points[i * 2].toInt().toShort()
            result[out + 1] = points[i * 2 + 1].toInt().toShort()
            out += 2
        }
        return result
    }

    private fun hasEnoughCurvature(points: List<Float>, middle: Int): Boolean {
        val startIndex = middle - CURVATURE_NEIGHBORHOOD
        val endIndex = middle + CURVATURE_NEIGHBORHOOD
        if (startIndex < 0 || endIndex >= points.size / 2) return false

        val radians = arcInRadians(
            points[startIndex * 2], points[startIndex * 2 + 1],
            points[middle * 2], points[middle * 2 + 1],
            points[endIndex * 2], points[endIndex * 2 + 1]
        )
        return radians <= CURVATURE_THRESHOLD
    }

    companion object {
        private val CURVATURE_THRESHOLD = Math.toRadians(170.0)
        private const val CURVATURE_NEIGHBORHOOD = 1
        private const val MINIMUM_DISTANCE_FILTER = 1_000_000.0
        private const val PROXIMITY_PENALTY_FACTOR = 0.000667
        private const val END_PROXIMITY_PENALTY_FACTOR = 0.000333
        private const val END_DIST_THRESHOLD_MULTIPLIER = 25f
        private const val MAX_GESTURE_LENGTH = 1024

        private fun arcInRadians(
            startX: Float, startY: Float,
            middleX: Float, middleY: Float,
            endX: Float, endY: Float
        ): Double {
            val firstDx = startX - middleX
            val firstDy = startY - middleY
            val secondDx = endX - middleX
            val secondDy = endY - middleY

            val firstLength = sqrt((firstDx * firstDx + firstDy * firstDy).toDouble())
            val secondLength = sqrt((secondDx * secondDx + secondDy * secondDy).toDouble())
            if (firstLength == 0.0 || secondLength == 0.0) return 0.0

            val dot = (firstDx * secondDx + firstDy * secondDy).toDouble()
            val cosine = (dot / (firstLength * secondLength)).coerceIn(-1.0, 1.0)
            return acos(cosine)
        }

        /**
         * Суммарное расстояние между путём пользователя и путём слова с учётом
         * направления сегментов (совпало — без штрафа, противоположно — двойной штраф).
         */
        fun calculateDistanceBetweenUserPathAndWord(
            actualUserPath: ShortArray,
            generatedWordPath: ShortArray,
            maxDistance: Double
        ): Double {
            if (actualUserPath.size < 2 || generatedWordPath.isEmpty()) return Double.MAX_VALUE

            var cumulative = 0.0
            var generatedIndex = 0
            var lastDirectionX = 0.0
            var lastDirectionY = 0.0
            var hasLastDirection = false

            var userIndex = 0
            while (userIndex < actualUserPath.size) {
                val userX = actualUserPath[userIndex].toDouble()
                val userY = actualUserPath[userIndex + 1].toDouble()

                var wordX = generatedWordPath[generatedIndex].toDouble()
                var wordY = generatedWordPath[generatedIndex + 1].toDouble()
                var distance = dist(userX, userY, wordX, wordY)

                if (generatedIndex < generatedWordPath.size - 2) {
                    val nextX = generatedWordPath[generatedIndex + 2].toDouble()
                    val nextY = generatedWordPath[generatedIndex + 3].toDouble()
                    val nextDistance = dist(userX, userY, nextX, nextY)
                    if (nextDistance < distance) {
                        generatedIndex += 2
                        distance = nextDistance
                        wordX = nextX
                        wordY = nextY
                    }
                }

                var multiplier = 1.0
                val hasPreviousUserPoint = userIndex >= 2
                val hasPreviousGeneratedPoint = generatedIndex >= 2
                if (hasPreviousUserPoint && hasPreviousGeneratedPoint) {
                    val gestureDx = userX - actualUserPath[userIndex - 2]
                    val gestureDy = userY - actualUserPath[userIndex - 1]
                    val wordDx = wordX - generatedWordPath[generatedIndex - 2]
                    val wordDy = wordY - generatedWordPath[generatedIndex - 1]
                    multiplier = 1.0 + (1.0 - cosineOfAngle(gestureDx, gestureDy, wordDx, wordDy))
                    lastDirectionX = gestureDx
                    lastDirectionY = gestureDy
                    hasLastDirection = true
                }

                cumulative += distance * multiplier
                if (cumulative > maxDistance) return Double.MAX_VALUE
                userIndex += 2
            }

            val lastUserX = actualUserPath[actualUserPath.size - 2].toDouble()
            val lastUserY = actualUserPath[actualUserPath.size - 1].toDouble()

            while (generatedIndex < generatedWordPath.size) {
                val wordX = generatedWordPath[generatedIndex].toDouble()
                val wordY = generatedWordPath[generatedIndex + 1].toDouble()

                var multiplier = 1.0
                if (hasLastDirection && generatedIndex >= 2) {
                    val wordDx = wordX - generatedWordPath[generatedIndex - 2]
                    val wordDy = wordY - generatedWordPath[generatedIndex - 1]
                    multiplier =
                        1.0 + (1.0 - cosineOfAngle(lastDirectionX, lastDirectionY, wordDx, wordDy))
                }

                cumulative += dist(lastUserX, lastUserY, wordX, wordY) * multiplier
                if (cumulative > maxDistance) return Double.MAX_VALUE
                generatedIndex += 2
            }

            return cumulative
        }

        private fun cosineOfAngle(v1x: Double, v1y: Double, v2x: Double, v2y: Double): Double {
            val magnitude1 = v1x * v1x + v1y * v1y
            val magnitude2 = v2x * v2x + v2y * v2y
            if (magnitude1 == 0.0 || magnitude2 == 0.0) return 1.0

            val dot = v1x * v2x + v1y * v2y
            val magnitude = sqrt(magnitude1 * magnitude2)
            return (dot / magnitude).coerceIn(-1.0, 1.0)
        }

        private fun dist(x1: Double, y1: Double, x2: Double, y2: Double): Double {
            val dx = x2 - x1
            val dy = y2 - y1
            return sqrt(dx * dx + dy * dy)
        }
    }
}