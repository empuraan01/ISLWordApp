package com.example.islwordapp.feedback

import com.example.islwordapp.ISLClassifier
import com.example.islwordapp.camera.CaptureStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackAdvisorTest {

    private fun prediction(
        label: String = "Cat",
        confidence: Float = 0.9f,
        top2: String = "Dog",
        top2Confidence: Float = 0.05f,
        reliable: Boolean = true
    ) = ISLClassifier.Prediction(
        label = label,
        confidence = confidence,
        probabilities = FloatArray(20),
        isReliable = reliable,
        top2Label = top2,
        top2Confidence = top2Confidence,
        margin = confidence - top2Confidence
    )

    private val goodStats = CaptureStats(framesRecorded = 80, noHandFrames = 5, fps = 25f)

    @Test
    fun freePracticeReliableIsRecognized() =
        assertEquals(Feedback.Recognized("Cat"), FeedbackAdvisor.advise(prediction(), goodStats, null))

    @Test
    fun targetMatchIsCorrectIgnoringCase() =
        assertEquals(Feedback.Correct("Cat"), FeedbackAdvisor.advise(prediction(), goodStats, "CAT"))

    @Test
    fun reliableMismatchIsWrongSign() =
        assertEquals(
            Feedback.WrongSign("Dog", "Cat"),
            FeedbackAdvisor.advise(prediction(), goodStats, "Dog")
        )

    @Test
    fun reliableResultTrustedEvenIfShort() =
        assertEquals(
            Feedback.Correct("Cat"),
            FeedbackAdvisor.advise(prediction(), CaptureStats(10, 0, 25f), "Cat")
        )

    @Test
    fun unreliableWithFewFramesIsTooShort() =
        assertEquals(
            Feedback.TooShort,
            FeedbackAdvisor.advise(prediction(reliable = false), CaptureStats(12, 0, 25f), "Cat")
        )

    @Test
    fun unreliableWithManyMissingFramesIsHandsOutOfFrame() =
        assertEquals(
            Feedback.HandsOutOfFrame,
            FeedbackAdvisor.advise(prediction(reliable = false), CaptureStats(40, 40, 25f), "Cat")
        )

    @Test
    fun unreliableWithSmallMarginIsCloseCall() =
        assertEquals(
            Feedback.CloseCall("Cat", "Dog"),
            FeedbackAdvisor.advise(
                prediction(confidence = 0.45f, top2Confidence = 0.40f, reliable = false),
                goodStats,
                "Cat"
            )
        )

    @Test
    fun unreliableOtherwiseIsUnclear() =
        assertEquals(
            Feedback.Unclear,
            FeedbackAdvisor.advise(
                prediction(confidence = 0.55f, top2Confidence = 0.10f, reliable = false),
                goodStats,
                "Cat"
            )
        )

    @Test
    fun captureProblemsDoNotCountAsAttempts() {
        assertFalse(Feedback.TooShort.countsAsAttempt)
        assertFalse(Feedback.HandsOutOfFrame.countsAsAttempt)
        assertFalse(Feedback.Recognized("Cat").countsAsAttempt)
        assertTrue(Feedback.Correct("Cat").countsAsAttempt)
        assertTrue(Feedback.WrongSign("Cat", "Dog").countsAsAttempt)
        assertTrue(Feedback.CloseCall("Cat", "Dog").countsAsAttempt)
        assertTrue(Feedback.Unclear.countsAsAttempt)
    }
}
