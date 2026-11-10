package com.example.islwordapp.camera

import kotlin.math.abs

enum class FramingStatus { NO_HANDS, TOO_CLOSE, TOO_FAR, OFF_CENTER, GOOD }

/**
 * Turns detected hand landmarks into a simple "how am I framed" status.
 * Thresholds are first guesses and should be tuned on a real phone.
 */
object FramingAnalyzer {

    /** A landmark this close to the image edge means the hand is partly cut off. */
    const val EDGE_MARGIN = 0.02f

    /** A single hand spanning more than this fraction of the frame is too close. */
    const val MAX_HAND_SIZE = 0.55f

    /** If the largest hand spans less than this, the signer is too far away. */
    const val MIN_HAND_SIZE = 0.10f

    /** How far the hands' centre may drift from the frame centre. */
    const val MAX_CENTER_OFFSET_X = 0.30f
    const val MAX_CENTER_OFFSET_Y = 0.35f

    /** [hands]: each hand is x0,y0,x1,y1,... normalized to [0,1]. */
    fun analyze(hands: List<FloatArray>): FramingStatus {
        val valid = hands.filter { it.size >= 2 }
        if (valid.isEmpty()) return FramingStatus.NO_HANDS

        var sumX = 0f
        var sumY = 0f
        var count = 0
        var largest = 0f

        for (hand in valid) {
            var minX = 1f
            var maxX = 0f
            var minY = 1f
            var maxY = 0f
            for (i in 0 until hand.size / 2) {
                val x = hand[2 * i]
                val y = hand[2 * i + 1]
                if (x < EDGE_MARGIN || x > 1 - EDGE_MARGIN || y < EDGE_MARGIN || y > 1 - EDGE_MARGIN) {
                    return FramingStatus.OFF_CENTER
                }
                minX = minOf(minX, x); maxX = maxOf(maxX, x)
                minY = minOf(minY, y); maxY = maxOf(maxY, y)
                sumX += x; sumY += y; count++
            }
            val size = maxOf(maxX - minX, maxY - minY)
            if (size > MAX_HAND_SIZE) return FramingStatus.TOO_CLOSE
            largest = maxOf(largest, size)
        }

        if (largest < MIN_HAND_SIZE) return FramingStatus.TOO_FAR

        val cx = sumX / count
        val cy = sumY / count
        if (abs(cx - 0.5f) > MAX_CENTER_OFFSET_X || abs(cy - 0.5f) > MAX_CENTER_OFFSET_Y) {
            return FramingStatus.OFF_CENTER
        }

        return FramingStatus.GOOD
    }
}
