package com.example.islwordapp.progress

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.util.TimeZone

/**
 * Saves [ProgressState] as JSON in SharedPreferences. Small, so reads and
 * writes happen on the main thread. Each screen makes its own instance and
 * calls [reload] in onResume to pick up changes made elsewhere.
 */
class ProgressStore(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val prefs = context.applicationContext.getSharedPreferences("progress", Context.MODE_PRIVATE)

    var state: ProgressState = load()
        private set

    fun today(): Long = ProgressRules.epochDay(clock(), TimeZone.getDefault())

    fun reload() {
        state = load()
    }

    fun recordAttempt(word: String, correct: Boolean): ProgressState {
        state = ProgressRules.recordAttempt(state, word, correct, today())
        save()
        return state
    }

    fun recordSkip(word: String): ProgressState {
        state = ProgressRules.recordSkip(state, word, today())
        save()
        return state
    }

    fun status(word: String): WordStatus = ProgressRules.status(state.of(word))

    fun displayedStreak(): Int = ProgressRules.displayedStreak(state.streak, today())

    fun masteredWords(): Set<String> = ProgressRules.masteredWords(state)

    private fun load(): ProgressState {
        val raw = prefs.getString(KEY_STATE, null) ?: return ProgressState()
        return try {
            fromJson(JSONObject(raw))
        } catch (e: Exception) {
            Log.e("ISL_PROGRESS", "Corrupt progress data; starting fresh", e)
            ProgressState()
        }
    }

    private fun save() {
        prefs.edit().putString(KEY_STATE, toJson(state).toString()).apply()
    }

    private fun toJson(s: ProgressState): JSONObject {
        val words = JSONObject()
        for ((word, p) in s.words) {
            words.put(
                word,
                JSONObject()
                    .put("attempts", p.attempts)
                    .put("successes", p.successes)
                    .put("run", p.run)
                    .put("failRun", p.failRun)
                    .put("mastered", p.mastered)
                    .put("skips", p.skips)
                    .put("lastDay", p.lastPracticedDay)
            )
        }
        val streak = JSONObject()
            .put("current", s.streak.current)
            .put("best", s.streak.best)
            .put("lastSuccessDay", s.streak.lastSuccessDay)
        return JSONObject().put("version", 1).put("words", words).put("streak", streak)
    }

    private fun fromJson(json: JSONObject): ProgressState {
        val wordsJson = json.optJSONObject("words") ?: JSONObject()
        val words = wordsJson.keys().asSequence().associateWith { word ->
            val p = wordsJson.getJSONObject(word)
            WordProgress(
                attempts = p.optInt("attempts"),
                successes = p.optInt("successes"),
                run = p.optInt("run"),
                failRun = p.optInt("failRun"),
                mastered = p.optBoolean("mastered"),
                skips = p.optInt("skips"),
                lastPracticedDay = p.optLong("lastDay", -1)
            )
        }
        val s = json.optJSONObject("streak") ?: JSONObject()
        val streak = Streak(
            current = s.optInt("current"),
            best = s.optInt("best"),
            lastSuccessDay = s.optLong("lastSuccessDay", -1)
        )
        return ProgressState(words, streak)
    }

    private companion object {
        const val KEY_STATE = "state"
    }
}
