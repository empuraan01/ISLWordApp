package com.example.islwordapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class FeaturePreprocessorTest {

    private val n = FeaturePreprocessor.POSITION_FEATURES

    @Test
    fun outputShapeIsFramesBy252() {
        val input = Array(100) { FloatArray(n) { 0.5f } }
        val out = FeaturePreprocessor.buildInput(input)
        assertEquals(100, out.size)
        assertTrue(out.all { it.size == 252 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongFeatureCount() {
        FeaturePreprocessor.buildInput(arrayOf(FloatArray(63)))
    }

    @Test
    fun allZeroInputStaysZero() {
        val out = FeaturePreprocessor.buildInput(Array(100) { FloatArray(n) })
        assertTrue(out.all { row -> row.all { it == 0f } })
    }

    @Test
    fun normalizationUsesOnlyNonZeroValuesAndKeepsZerosZero() {
        // Non-zero values: 1, 3 -> mean 2, population std 1.
        val frame = FloatArray(n)
        frame[0] = 1f
        frame[1] = 3f
        val out = FeaturePreprocessor.normalizeNonZeroMeanStd(arrayOf(frame))

        assertEquals(-1f, out[0][0], 1e-6f)
        assertEquals(1f, out[0][1], 1e-6f)
        assertEquals(0f, out[0][2], 0f) // missing stays missing
    }

    @Test
    fun normalizedNonZeroValuesHaveMeanZeroStdOne() {
        val input = Array(10) { t -> FloatArray(n) { f -> if (f < 63) 0.1f + t * 0.01f + f * 0.003f else 0f } }
        val out = FeaturePreprocessor.normalizeNonZeroMeanStd(input)
        val values = out.flatMap { row -> row.take(63) }

        val mean = values.average()
        val std = sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
        assertEquals(0.0, mean, 1e-4)
        assertEquals(1.0, std, 1e-4)
        assertTrue(out.all { row -> row.drop(63).all { it == 0f } })
    }

    @Test
    fun constantInputIsLeftUnscaled() {
        val input = Array(5) { FloatArray(n) { 0.7f } }
        val out = FeaturePreprocessor.normalizeNonZeroMeanStd(input)
        assertEquals(0.7f, out[3][10], 0f)
    }

    @Test
    fun motionIsDeltaOnlyBetweenTwoHandFrames() {
        val a = FloatArray(n) { 1f }
        val b = FloatArray(n) { 3f }
        val empty = FloatArray(n)
        val c = FloatArray(n) { 5f }

        val motion = FeaturePreprocessor.computeMotion(arrayOf(a, b, empty, c))

        assertTrue("first frame has no motion", motion[0].all { it == 0f })
        assertTrue(motion[1].all { it == 2f })
        assertTrue("no-hand frame has no motion", motion[2].all { it == 0f })
        assertTrue("frame after a gap has no motion", motion[3].all { it == 0f })
    }

    @Test
    fun buildInputConcatenatesPositionThenMotion() {
        val input = Array(3) { t -> FloatArray(n) { f -> 1f + t + f * 0.01f } }
        val out = FeaturePreprocessor.buildInput(input)
        val pos = FeaturePreprocessor.normalizeNonZeroMeanStd(input)

        assertEquals(pos[2][5], out[2][5], 0f)
        assertEquals(pos[2][5] - pos[1][5], out[2][n + 5], 1e-6f)
    }
}
