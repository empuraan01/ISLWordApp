package com.example.islwordapp.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCaptureControllerTest {

    private fun controller() = AutoCaptureController(
        countdownMs = 3_000, minFrames = 15, maxFrames = 100, handLossStopMs = 600, abandonMs = 3_000
    )

    /** Arms and runs hands-visible frames until recording starts at t=3000. */
    private fun recording(c: AutoCaptureController): Long {
        c.arm()
        c.onFrame(0, handsVisible = true, recordedFrames = 0)
        val step = c.onFrame(3_000, handsVisible = true, recordedFrames = 0)
        assertTrue(step.startRecording)
        return 3_000
    }

    @Test
    fun idleIgnoresFrames() {
        val c = controller()
        val step = c.onFrame(0, handsVisible = true, recordedFrames = 0)
        assertEquals(CaptureState.IDLE, step.state)
        assertFalse(step.startRecording)
    }

    @Test
    fun armedWaitsForHands() {
        val c = controller()
        c.arm()
        assertEquals(CaptureState.WAITING_FOR_HANDS, c.onFrame(0, false, 0).state)
        assertEquals(CaptureState.COUNTDOWN, c.onFrame(100, true, 0).state)
    }

    @Test
    fun countdownTicksThreeTwoOneThenRecords() {
        val c = controller()
        c.arm()
        assertEquals(3, c.onFrame(0, true, 0).countdownSecondsLeft)
        assertEquals(3, c.onFrame(500, true, 0).countdownSecondsLeft)
        assertEquals(2, c.onFrame(1_200, true, 0).countdownSecondsLeft)
        assertEquals(1, c.onFrame(2_500, true, 0).countdownSecondsLeft)

        val step = c.onFrame(3_000, true, 0)
        assertEquals(CaptureState.RECORDING, step.state)
        assertTrue(step.startRecording)
    }

    @Test
    fun losingHandsDuringCountdownRestartsIt() {
        val c = controller()
        c.arm()
        c.onFrame(0, true, 0)
        c.onFrame(2_000, true, 0)
        assertEquals(CaptureState.WAITING_FOR_HANDS, c.onFrame(2_100, false, 0).state)

        // Countdown starts over from the next hand frame.
        assertEquals(3, c.onFrame(2_200, true, 0).countdownSecondsLeft)
        assertFalse(c.onFrame(5_000, true, 0).startRecording)
        assertTrue(c.onFrame(5_200, true, 0).startRecording)
    }

    @Test
    fun stopsWhenMaxFramesReached() {
        val c = controller()
        var t = recording(c)
        for (frames in 0 until 100) {
            t += 33
            assertFalse(c.onFrame(t, true, frames).stopRecording)
        }
        val step = c.onFrame(t + 33, true, 100)
        assertTrue(step.stopRecording)
        assertEquals(CaptureState.PROCESSING, step.state)
    }

    @Test
    fun stopsWhenHandsDropAfterEnoughFrames() {
        val c = controller()
        val t = recording(c)
        c.onFrame(t + 500, true, 20)                          // last hand seen
        assertFalse(c.onFrame(t + 900, false, 20).stopRecording) // gone 400ms
        assertTrue(c.onFrame(t + 1_100, false, 20).stopRecording) // gone 600ms
    }

    @Test
    fun briefHandLossBeforeMinFramesDoesNotStop() {
        val c = controller()
        val t = recording(c)
        c.onFrame(t + 100, true, 5)
        assertFalse(c.onFrame(t + 1_000, false, 5).stopRecording)
        assertFalse(c.onFrame(t + 1_100, true, 5).stopRecording)
    }

    @Test
    fun abandonsIfHandsGoneLongBeforeMinFrames() {
        val c = controller()
        val t = recording(c)
        c.onFrame(t + 100, true, 3)
        assertFalse(c.onFrame(t + 3_000, false, 3).stopRecording)
        assertTrue(c.onFrame(t + 3_100, false, 3).stopRecording)
    }

    @Test
    fun resetReturnsToIdleFromAnyState() {
        val c = controller()
        recording(c)
        c.reset()
        assertEquals(CaptureState.IDLE, c.state)
        assertFalse(c.onFrame(10_000, true, 50).stopRecording)
    }
}
