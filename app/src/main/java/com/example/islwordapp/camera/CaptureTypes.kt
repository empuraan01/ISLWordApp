package com.example.islwordapp.camera

/** Where a capture attempt is, for driving the UI. */
enum class CaptureState {
    /** Not capturing. Waiting for the user to press Start. */
    IDLE,

    /** Auto mode armed; waiting for hands to appear. */
    WAITING_FOR_HANDS,

    /** Auto mode; hands visible, counting down before recording. */
    COUNTDOWN,

    /** Collecting frames. */
    RECORDING,

    /** Recording finished; the model is classifying. */
    PROCESSING
}

enum class CaptureMode { AUTO, MANUAL }

/**
 * How a recording went, used to give actionable feedback.
 * [framesRecorded] counts hand frames kept; [noHandFrames] counts frames
 * seen while recording that had no hands (and were dropped).
 */
data class CaptureStats(
    val framesRecorded: Int,
    val noHandFrames: Int,
    val fps: Float
) {
    val noHandRatio: Float
        get() {
            val total = framesRecorded + noHandFrames
            return if (total == 0) 1f else noHandFrames.toFloat() / total
        }
}

/**
 * One frame's detected hands, for the overlay and framing guide.
 * Each hand is 21 landmarks flattened as x0,y0,x1,y1,... normalized to
 * [0,1] in the (rotated, un-mirrored) analysis image.
 */
class HandFrame(
    val hands: List<FloatArray>,
    val imageWidth: Int,
    val imageHeight: Int
)
