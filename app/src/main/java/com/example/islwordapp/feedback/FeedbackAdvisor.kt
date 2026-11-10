package com.example.islwordapp.feedback

import com.example.islwordapp.ISLClassifier
import com.example.islwordapp.camera.CaptureStats

/** What to tell the user about one attempt. */
sealed interface Feedback {
    /** Free practice: the model is confident it saw [label]. */
    data class Recognized(val label: String) : Feedback

    /** Targeted: confidently matched the target. */
    data class Correct(val label: String) : Feedback

    /** Targeted: confidently saw a different sign. */
    data class WrongSign(val target: String, val got: String) : Feedback

    /** Too few hand frames to judge. */
    object TooShort : Feedback

    /** Hands were missing for much of the recording (or entirely). */
    object HandsOutOfFrame : Feedback

    /** Model torn between two signs. */
    data class CloseCall(val first: String, val second: String) : Feedback

    /** Model not confident, no specific cause found. */
    object Unclear : Feedback
}

/**
 * Whether this outcome should count toward the word's progress.
 * Capture problems (too short, hands out of frame) are not the learner's
 * signing, so they don't count as failed attempts.
 */
val Feedback.countsAsAttempt: Boolean
    get() = when (this) {
        is Feedback.Correct, is Feedback.WrongSign, is Feedback.CloseCall, Feedback.Unclear -> true
        is Feedback.Recognized, Feedback.TooShort, Feedback.HandsOutOfFrame -> false
    }

/** Pure mapping from a prediction + capture stats to [Feedback]. */
object FeedbackAdvisor {

    /** Fewer hand frames than this is treated as "hold it longer". */
    const val MIN_FRAMES = 20

    /** More than this share of no-hand frames means hands left the frame. */
    const val MAX_NO_HAND_RATIO = 0.4f

    /** Below this top-1/top-2 gap the model is torn between two signs. */
    const val CLOSE_CALL_MARGIN = 0.2f

    /** [target] is null in free practice. */
    fun advise(
        prediction: ISLClassifier.Prediction,
        stats: CaptureStats,
        target: String?
    ): Feedback {
        if (prediction.isReliable) {
            return when {
                target == null -> Feedback.Recognized(prediction.label)
                prediction.label.equals(target, ignoreCase = true) -> Feedback.Correct(prediction.label)
                else -> Feedback.WrongSign(target, prediction.label)
            }
        }

        return when {
            stats.framesRecorded < MIN_FRAMES -> Feedback.TooShort
            stats.noHandRatio > MAX_NO_HAND_RATIO -> Feedback.HandsOutOfFrame
            prediction.margin < CLOSE_CALL_MARGIN ->
                Feedback.CloseCall(prediction.label, prediction.top2Label)
            else -> Feedback.Unclear
        }
    }

    /** Recording ended with no hand frames at all. */
    fun forNoFrames(): Feedback = Feedback.HandsOutOfFrame
}
