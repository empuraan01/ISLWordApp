package com.example.islwordapp.camera

import kotlin.math.ceil

/**
 * Hands-free capture state machine. Pure (no Android) so it's unit-tested.
 *
 *   IDLE --arm()--> WAITING_FOR_HANDS --hands--> COUNTDOWN --3s--> RECORDING --stop--> PROCESSING
 *                        ^                          |
 *                        +------ hands lost --------+
 *
 * Recording stops when [maxFrames] hand frames are collected, or when hands
 * have been gone for [handLossStopMs] after at least [minFrames] frames.
 * If hands vanish before [minFrames] it gives up after [abandonMs] (the
 * result then reports "too short" rather than hanging forever).
 *
 * Methods are synchronized: arm()/cancel() come from the main thread,
 * onFrame() from the camera thread.
 */
class AutoCaptureController(
    private val countdownMs: Long = 3_000,
    private val minFrames: Int = 15,
    private val maxFrames: Int = 100,
    private val handLossStopMs: Long = 600,
    private val abandonMs: Long = 3_000
) {

    data class Step(
        val state: CaptureState,
        val countdownSecondsLeft: Int = 0,
        val startRecording: Boolean = false,
        val stopRecording: Boolean = false
    )

    @get:Synchronized
    var state: CaptureState = CaptureState.IDLE
        private set

    private var countdownStartMs = 0L
    private var lastHandMs = 0L

    @Synchronized
    fun arm() {
        state = CaptureState.WAITING_FOR_HANDS
    }

    /** Back to IDLE, from any state (Cancel, or after a result is shown). */
    @Synchronized
    fun reset() {
        state = CaptureState.IDLE
    }

    /**
     * Feed one analysed frame. [recordedFrames] is how many hand frames the
     * buffer holds so far (before this frame is added).
     */
    @Synchronized
    fun onFrame(timestampMs: Long, handsVisible: Boolean, recordedFrames: Int): Step {
        when (state) {
            CaptureState.IDLE, CaptureState.PROCESSING -> Unit

            CaptureState.WAITING_FOR_HANDS -> if (handsVisible) {
                state = CaptureState.COUNTDOWN
                countdownStartMs = timestampMs
                return Step(state, countdownSecondsLeft = secondsLeft(timestampMs))
            }

            CaptureState.COUNTDOWN -> {
                if (!handsVisible) {
                    state = CaptureState.WAITING_FOR_HANDS
                    return Step(state)
                }
                if (timestampMs - countdownStartMs >= countdownMs) {
                    state = CaptureState.RECORDING
                    lastHandMs = timestampMs
                    return Step(state, startRecording = true)
                }
                return Step(state, countdownSecondsLeft = secondsLeft(timestampMs))
            }

            CaptureState.RECORDING -> {
                if (handsVisible) lastHandMs = timestampMs
                val goneMs = timestampMs - lastHandMs

                val stop = recordedFrames >= maxFrames ||
                    (recordedFrames >= minFrames && goneMs >= handLossStopMs) ||
                    goneMs >= abandonMs

                if (stop) {
                    state = CaptureState.PROCESSING
                    return Step(state, stopRecording = true)
                }
            }
        }
        return Step(state)
    }

    private fun secondsLeft(timestampMs: Long): Int {
        val remaining = countdownMs - (timestampMs - countdownStartMs)
        return ceil(remaining / 1000.0).toInt().coerceAtLeast(1)
    }
}
