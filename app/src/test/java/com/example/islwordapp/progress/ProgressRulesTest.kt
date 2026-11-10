package com.example.islwordapp.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ProgressRulesTest {

    private val day = 20_000L

    private fun ProgressState.attempt(word: String, correct: Boolean, today: Long = day) =
        ProgressRules.recordAttempt(this, word, correct, today)

    @Test
    fun newWordIsNotStarted() =
        assertEquals(WordStatus.NOT_STARTED, ProgressRules.status(ProgressState().of("Cat")))

    @Test
    fun anyAttemptMakesItLearning() {
        val s = ProgressState().attempt("Cat", correct = false)
        assertEquals(WordStatus.LEARNING, ProgressRules.status(s.of("Cat")))
    }

    @Test
    fun skipAloneMakesItLearning() {
        val s = ProgressRules.recordSkip(ProgressState(), "Cat", day)
        assertEquals(WordStatus.LEARNING, ProgressRules.status(s.of("Cat")))
        assertEquals(1, s.of("Cat").skips)
    }

    @Test
    fun threeCorrectInARowMasters() {
        var s = ProgressState()
        s = s.attempt("Cat", true).attempt("Cat", true)
        assertFalse(s.of("Cat").mastered)
        s = s.attempt("Cat", true)
        assertEquals(WordStatus.MASTERED, ProgressRules.status(s.of("Cat")))
    }

    @Test
    fun aFailureResetsTheRun() {
        val s = ProgressState()
            .attempt("Cat", true).attempt("Cat", true)
            .attempt("Cat", false)
            .attempt("Cat", true).attempt("Cat", true)
        assertFalse(s.of("Cat").mastered)
        assertEquals(2, s.of("Cat").run)
        assertEquals(5, s.of("Cat").attempts)
        assertEquals(4, s.of("Cat").successes)
    }

    @Test
    fun oneFailureKeepsMasteryTwoInARowLosesIt() {
        var s = ProgressState().attempt("Cat", true).attempt("Cat", true).attempt("Cat", true)
        s = s.attempt("Cat", false)
        assertTrue(s.of("Cat").mastered)
        s = s.attempt("Cat", false)
        assertFalse(s.of("Cat").mastered)
        assertEquals(WordStatus.LEARNING, ProgressRules.status(s.of("Cat")))
    }

    @Test
    fun streakCountsConsecutiveDaysWithACorrectSign() {
        var s = ProgressState().attempt("Cat", true, day)
        assertEquals(1, s.streak.current)
        s = s.attempt("Dog", true, day) // same day: unchanged
        assertEquals(1, s.streak.current)
        s = s.attempt("Cat", true, day + 1)
        s = s.attempt("Cat", true, day + 2)
        assertEquals(3, s.streak.current)
        assertEquals(3, s.streak.best)
    }

    @Test
    fun failedAttemptsDoNotExtendTheStreak() {
        var s = ProgressState().attempt("Cat", true, day)
        s = s.attempt("Cat", false, day + 1)
        assertEquals(1, s.streak.current)
        assertEquals(day, s.streak.lastSuccessDay)
    }

    @Test
    fun missingADayRestartsTheStreakButKeepsBest() {
        var s = ProgressState()
            .attempt("Cat", true, day).attempt("Cat", true, day + 1).attempt("Cat", true, day + 2)
        s = s.attempt("Cat", true, day + 4)
        assertEquals(1, s.streak.current)
        assertEquals(3, s.streak.best)
    }

    @Test
    fun displayedStreakExpiresAfterAMissedDay() {
        val streak = Streak(current = 4, best = 4, lastSuccessDay = day)
        assertEquals(4, ProgressRules.displayedStreak(streak, day))
        assertEquals(4, ProgressRules.displayedStreak(streak, day + 1)) // still alive today
        assertEquals(0, ProgressRules.displayedStreak(streak, day + 2))
    }

    @Test
    fun epochDayUsesLocalMidnight() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata") // UTC+5:30
        // 2026-11-10 18:29:59 UTC = 23:59:59 IST, and one second later is the next IST day.
        val beforeMidnight = 1_794_335_399_000L
        val afterMidnight = beforeMidnight + 1_000
        assertEquals(
            ProgressRules.epochDay(beforeMidnight, ist) + 1,
            ProgressRules.epochDay(afterMidnight, ist)
        )
        // Same instant is still the earlier day in UTC.
        val utc = TimeZone.getTimeZone("UTC")
        assertEquals(ProgressRules.epochDay(beforeMidnight, utc), ProgressRules.epochDay(afterMidnight, utc))
    }

    @Test
    fun epochDayHandlesDstShift() {
        val ny = TimeZone.getTimeZone("America/New_York")
        // 2026-03-08 is the US spring-forward day; 00:30 and 23:30 local are the same day.
        val earlyLocal = 1_772_947_800_000L // 2026-03-08 05:30 UTC = 00:30 EST
        val lateLocal = 1_773_027_000_000L  // 2026-03-09 03:30 UTC = 23:30 EDT (Mar 8)
        assertEquals(ProgressRules.epochDay(earlyLocal, ny), ProgressRules.epochDay(lateLocal, ny))
    }
}
