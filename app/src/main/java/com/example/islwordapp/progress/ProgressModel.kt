package com.example.islwordapp.progress

import java.util.TimeZone

enum class WordStatus { NOT_STARTED, LEARNING, MASTERED }

data class WordProgress(
    val attempts: Int = 0,
    val successes: Int = 0,
    /** Consecutive correct attempts. */
    val run: Int = 0,
    /** Consecutive failed attempts. */
    val failRun: Int = 0,
    val mastered: Boolean = false,
    val skips: Int = 0,
    /** Local epoch day of the last attempt or skip; -1 if never. */
    val lastPracticedDay: Long = -1
)

data class Streak(
    val current: Int = 0,
    val best: Int = 0,
    /** Local epoch day of the last correct sign; -1 if never. */
    val lastSuccessDay: Long = -1
)

data class ProgressState(
    val words: Map<String, WordProgress> = emptyMap(),
    val streak: Streak = Streak()
) {
    fun of(word: String): WordProgress = words[word] ?: WordProgress()
}

/**
 * Pure progress rules (no Android, injectable day) so they're unit-tested.
 *
 *  - Mastered: [MASTERY_RUN] correct attempts in a row.
 *  - Lost mastery: [UNMASTER_FAIL_RUN] failed attempts in a row.
 *  - Streak: consecutive local calendar days with at least one correct sign.
 */
object ProgressRules {

    const val MASTERY_RUN = 3
    const val UNMASTER_FAIL_RUN = 2

    private const val DAY_MS = 86_400_000L

    fun status(p: WordProgress): WordStatus = when {
        p.mastered -> WordStatus.MASTERED
        p.attempts == 0 && p.skips == 0 -> WordStatus.NOT_STARTED
        else -> WordStatus.LEARNING
    }

    fun recordAttempt(state: ProgressState, word: String, correct: Boolean, today: Long): ProgressState {
        val p = state.of(word)
        val updated = if (correct) {
            val run = p.run + 1
            p.copy(
                attempts = p.attempts + 1,
                successes = p.successes + 1,
                run = run,
                failRun = 0,
                mastered = p.mastered || run >= MASTERY_RUN,
                lastPracticedDay = today
            )
        } else {
            val failRun = p.failRun + 1
            p.copy(
                attempts = p.attempts + 1,
                run = 0,
                failRun = failRun,
                mastered = p.mastered && failRun < UNMASTER_FAIL_RUN,
                lastPracticedDay = today
            )
        }

        val streak = if (correct) bumpStreak(state.streak, today) else state.streak
        return state.copy(words = state.words + (word to updated), streak = streak)
    }

    fun recordSkip(state: ProgressState, word: String, today: Long): ProgressState {
        val p = state.of(word)
        val updated = p.copy(skips = p.skips + 1, run = 0, lastPracticedDay = today)
        return state.copy(words = state.words + (word to updated))
    }

    /** Streak to show today: a streak is only alive if the last success was today or yesterday. */
    fun displayedStreak(streak: Streak, today: Long): Int =
        if (streak.lastSuccessDay == today || streak.lastSuccessDay == today - 1) streak.current else 0

    fun masteredWords(state: ProgressState): Set<String> =
        state.words.filterValues { it.mastered }.keys

    /** Local calendar day number for [millis] in [timeZone] (DST-aware). */
    fun epochDay(millis: Long, timeZone: TimeZone): Long =
        Math.floorDiv(millis + timeZone.getOffset(millis), DAY_MS)

    private fun bumpStreak(streak: Streak, today: Long): Streak {
        val current = when (streak.lastSuccessDay) {
            today -> streak.current
            today - 1 -> streak.current + 1
            else -> 1
        }
        return Streak(current = current, best = maxOf(streak.best, current), lastSuccessDay = today)
    }
}
