package com.example.islwordapp.progress

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File

/**
 * "Was this right?" answers, appended as JSON lines to a private file on
 * the phone. Nothing is uploaded; this is groundwork for collecting
 * model-improvement data later, with consent.
 */
class FeedbackLog(context: Context) {

    private val file = File(context.applicationContext.filesDir, "feedback.jsonl")

    /** [actual] is the word the user says they signed, or null if unknown/correct. */
    fun record(predicted: String, confidence: Float, userSaysCorrect: Boolean, actual: String?) {
        val line = JSONObject()
            .put("ts", System.currentTimeMillis())
            .put("predicted", predicted)
            .put("confidence", confidence.toDouble())
            .put("correct", userSaysCorrect)
            .put("actual", actual ?: JSONObject.NULL)
        try {
            file.appendText(line.toString() + "\n")
        } catch (e: Exception) {
            Log.e("ISL_FEEDBACK", "Couldn't save feedback", e)
        }
    }
}
