package com.example.islwordapp.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class FramingAnalyzerTest {

    /** A square "hand" of 21 points centred at (cx, cy) spanning [size]. */
    private fun hand(cx: Float, cy: Float, size: Float): FloatArray {
        val out = FloatArray(42)
        for (i in 0 until 21) {
            val fx = (i % 5) / 4f - 0.5f
            val fy = (i / 5) / 4f - 0.5f
            out[2 * i] = cx + fx * size
            out[2 * i + 1] = cy + fy * size
        }
        return out
    }

    @Test
    fun noHands() = assertEquals(FramingStatus.NO_HANDS, FramingAnalyzer.analyze(emptyList()))

    @Test
    fun wellFramedHandIsGood() =
        assertEquals(FramingStatus.GOOD, FramingAnalyzer.analyze(listOf(hand(0.5f, 0.5f, 0.25f))))

    @Test
    fun twoWellFramedHandsAreGood() = assertEquals(
        FramingStatus.GOOD,
        FramingAnalyzer.analyze(listOf(hand(0.35f, 0.5f, 0.2f), hand(0.65f, 0.5f, 0.2f)))
    )

    @Test
    fun hugeHandIsTooClose() =
        assertEquals(FramingStatus.TOO_CLOSE, FramingAnalyzer.analyze(listOf(hand(0.5f, 0.5f, 0.7f))))

    @Test
    fun tinyHandIsTooFar() =
        assertEquals(FramingStatus.TOO_FAR, FramingAnalyzer.analyze(listOf(hand(0.5f, 0.5f, 0.05f))))

    @Test
    fun handCutOffAtEdgeIsOffCenter() =
        assertEquals(FramingStatus.OFF_CENTER, FramingAnalyzer.analyze(listOf(hand(0.1f, 0.5f, 0.2f))))

    @Test
    fun handInCornerIsOffCenter() =
        assertEquals(FramingStatus.OFF_CENTER, FramingAnalyzer.analyze(listOf(hand(0.85f, 0.15f, 0.12f))))
}
