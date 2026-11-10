package com.example.islwordapp.ui

import android.content.Context
import androidx.annotation.ColorRes
import com.example.islwordapp.R
import com.example.islwordapp.feedback.Feedback

enum class Tone(@param:ColorRes val color: Int, @param:ColorRes val container: Int) {
    GOOD(R.color.status_good, R.color.status_good_container),
    WARN(R.color.status_warn, R.color.status_warn_container),
    BAD(R.color.status_bad, R.color.status_bad_container),
    NEUTRAL(R.color.status_neutral, R.color.status_neutral_container)
}

data class FeedbackUi(val title: String, val message: String, val tone: Tone)

/** User-facing wording for each [Feedback]. */
fun Feedback.toUi(context: Context): FeedbackUi = with(context) {
    when (val f = this@toUi) {
        is Feedback.Recognized -> FeedbackUi(
            f.label.uppercase(), getString(R.string.fb_recognized_message, f.label.uppercase()), Tone.GOOD
        )
        is Feedback.Correct -> FeedbackUi(
            getString(R.string.fb_correct_title), getString(R.string.fb_correct_message, f.label.uppercase()), Tone.GOOD
        )
        is Feedback.WrongSign -> FeedbackUi(
            getString(R.string.fb_wrong_title),
            getString(R.string.fb_wrong_message, f.got.uppercase(), f.target.uppercase()),
            Tone.BAD
        )
        Feedback.TooShort -> FeedbackUi(
            getString(R.string.fb_too_short_title), getString(R.string.fb_too_short_message), Tone.WARN
        )
        Feedback.HandsOutOfFrame -> FeedbackUi(
            getString(R.string.fb_out_of_frame_title), getString(R.string.fb_out_of_frame_message), Tone.WARN
        )
        is Feedback.CloseCall -> FeedbackUi(
            getString(R.string.fb_close_call_title),
            getString(R.string.fb_close_call_message, f.first.uppercase(), f.second.uppercase()),
            Tone.WARN
        )
        Feedback.Unclear -> FeedbackUi(
            getString(R.string.fb_unclear_title), getString(R.string.fb_unclear_message), Tone.WARN
        )
    }
}

fun errorFeedbackUi(context: Context) = FeedbackUi(
    context.getString(R.string.fb_error_title), context.getString(R.string.fb_error_message), Tone.BAD
)
