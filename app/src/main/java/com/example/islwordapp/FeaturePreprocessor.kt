package com.example.islwordapp

import kotlin.math.sqrt

/**
 * Turns raw landmark frames into the v6 model input. Pure Kotlin (no
 * Android), so it can be unit-tested on the JVM. Must stay in lock-step
 * with training preprocessing (see preprocessing_config_20words_v6.json):
 *
 *  - normalization: per-sample mean/std over NON-ZERO position values;
 *    zeros (missing hand / padding) stay zero
 *  - motion: delta between consecutive normalized frames, only where both
 *    frames contain a hand; otherwise zero
 *  - output per frame: [126 normalized position | 126 motion] = 252
 */
object FeaturePreprocessor {

    const val POSITION_FEATURES = 126
    const val MOTION_FEATURES = 126
    const val TOTAL_FEATURES = POSITION_FEATURES + MOTION_FEATURES

    /** Returns [sequence.size] rows of [TOTAL_FEATURES] floats. */
    fun buildInput(sequence: Array<FloatArray>): Array<FloatArray> {
        for (frame in sequence) {
            require(frame.size == POSITION_FEATURES) {
                "Expected $POSITION_FEATURES landmark features per frame, got ${frame.size}"
            }
        }

        val position = normalizeNonZeroMeanStd(sequence)
        val motion = computeMotion(position)

        return Array(sequence.size) { t ->
            FloatArray(TOTAL_FEATURES).also { row ->
                position[t].copyInto(row, destinationOffset = 0)
                motion[t].copyInto(row, destinationOffset = POSITION_FEATURES)
            }
        }
    }

    internal fun normalizeNonZeroMeanStd(sequence: Array<FloatArray>): Array<FloatArray> {
        var count = 0
        var sum = 0.0
        for (frame in sequence) for (v in frame) if (v != 0f) { sum += v; count++ }

        if (count == 0) return sequence.map { it.copyOf() }.toTypedArray()

        val mean = (sum / count).toFloat()

        var variance = 0f
        for (frame in sequence) for (v in frame) if (v != 0f) {
            val d = v - mean
            variance += d * d
        }
        val std = sqrt(variance / count)

        if (std < 1e-6f) return sequence.map { it.copyOf() }.toTypedArray()

        return Array(sequence.size) { t ->
            FloatArray(sequence[t].size) { f ->
                val v = sequence[t][f]
                if (v != 0f) (v - mean) / std else 0f
            }
        }
    }

    internal fun computeMotion(position: Array<FloatArray>): Array<FloatArray> {
        val active = BooleanArray(position.size) { t -> position[t].any { it != 0f } }

        return Array(position.size) { t ->
            FloatArray(MOTION_FEATURES).also { row ->
                if (t > 0 && active[t] && active[t - 1]) {
                    for (f in 0 until MOTION_FEATURES) {
                        row[f] = position[t][f] - position[t - 1][f]
                    }
                }
            }
        }
    }
}
