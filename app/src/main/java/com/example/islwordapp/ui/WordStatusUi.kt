package com.example.islwordapp.ui

import android.content.res.ColorStateList
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.example.islwordapp.R
import com.example.islwordapp.progress.WordStatus

@get:StringRes
val WordStatus.label: Int
    get() = when (this) {
        WordStatus.NOT_STARTED -> R.string.status_not_started
        WordStatus.LEARNING -> R.string.status_learning
        WordStatus.MASTERED -> R.string.status_mastered
    }

private val WordStatus.tone: Tone
    get() = when (this) {
        WordStatus.NOT_STARTED -> Tone.NEUTRAL
        WordStatus.LEARNING -> Tone.WARN
        WordStatus.MASTERED -> Tone.GOOD
    }

/** Styles a Widget.ISL.Pill TextView for [status]. */
fun TextView.showStatus(status: WordStatus) {
    setText(status.label)
    applyTone(status.tone)
}

fun TextView.applyTone(tone: Tone) {
    setTextColor(ContextCompat.getColor(context, tone.color))
    backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, tone.container))
}

fun TextView.applyCameraPill(@ColorRes background: Int) {
    setTextColor(ContextCompat.getColor(context, R.color.camera_on_scrim))
    backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, background))
}
