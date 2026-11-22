package rs.sova.sova_app.activity

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GamificationTest {
    private val goal = 8000
    private val today = LocalDate.of(2026, 11, 18) // Wednesday

    private fun days(vararg steps: Long): Map<LocalDate, DayStats> =
        steps.reversed().mapIndexed { i, s -> today.minusDays(i.toLong()).let { it to DayStats(it, s, 0) } }.toMap()

    @Test
    fun xpPerDay() {
        assertEquals(80 + 50, Gamification.xpForDay(DayStats(today, 8000, 0), goal))
        assertEquals(200 + 240 + 50, Gamification.xpForDay(DayStats(today, 50_000, 500), goal))
        assertEquals(0, Gamification.xpForDay(DayStats(today, 0, 0), goal))
        assertEquals(60 + 50, Gamification.xpForDay(DayStats(today, 0, 30), goal)) // workout alone meets the goal
    }

    @Test
    fun levels() {
        assertEquals(1, Gamification.levelFor(0))
        assertEquals(1, Gamification.levelFor(249))
        assertEquals(2, Gamification.levelFor(250))
        assertEquals(3, Gamification.levelFor(750))
        assertEquals(10, Gamification.levelFor(11_250))
    }

    @Test
    fun dailyStreakSurvivesUnfinishedToday() {
        // 3 goal days, then today in progress.
        assertEquals(3, Gamification.dailyStreak(days(9000, 9000, 9000, 1000), today, goal))
        assertEquals(4, Gamification.dailyStreak(days(9000, 9000, 9000, 9000), today, goal))
        assertEquals(0, Gamification.dailyStreak(days(9000, 1000, 1000), today, goal))
    }

    @Test
    fun bestStreak() {
        assertEquals(3, Gamification.bestDailyStreak(days(9000, 9000, 1000, 9000, 9000, 9000, 1000), goal))
    }

    @Test
    fun weeklyStreak() {
        // Every day is a goal day from Mon 2 Nov; the current week (Mon 16–Wed 18) has only 3 so far.
        val history = (0L..16L).associate { offset ->
            val d = today.minusDays(offset)
            d to DayStats(d, 9000, 0)
        }
        assertEquals(2, Gamification.weeklyStreak(history.filterKeys { it >= LocalDate.of(2026, 11, 2) }, today, goal))
    }
}
