package rs.sova.sova_app.activity

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One night of sleep, assigned to the date you woke up. */
data class SleepNight(
    val date: LocalDate,
    val start: Instant,
    val end: Instant,
    val asleepMinutes: Long,
    val deepMinutes: Long = 0,
    val remMinutes: Long = 0,
    val lightMinutes: Long = 0,
    val awakeMinutes: Long = 0,
    /** False when the tracker only reported "asleep" without deep/REM/light stages. */
    val hasStages: Boolean = false,
) {
    val score: Int get() = Gamification.sleepScore(this)
}

data class DayStats(
    val date: LocalDate,
    val steps: Long,
    val exerciseMinutes: Long,
    val activeKcal: Int = 0,
    val totalKcal: Int = 0,
    val sleep: SleepNight? = null,
)

data class Achievement(
    val category: String,
    val emoji: String,
    val title: String,
    val description: String,
    val current: Double,
    val target: Double,
    val unit: String = "",
    val decimals: Int = 0,
) {
    val unlocked: Boolean get() = current >= target
    val progress: Float get() = (current / target).toFloat().coerceIn(0f, 1f)
    val progressText: String
        get() {
            val fmt = "%,.${decimals}f"
            val ru = Locale.forLanguageTag("ru")
            return "${fmt.format(ru, min(current, target))} / ${fmt.format(ru, target)}${if (unit.isNotEmpty()) " $unit" else ""}"
        }
}

/** Builds achievement lists tersely. */
class AchievementBuilder {
    val list = mutableListOf<Achievement>()
    fun add(cat: String, emoji: String, title: String, desc: String, current: Number, target: Number, unit: String = "", decimals: Int = 0) {
        list.add(Achievement(cat, emoji, title, desc, current.toDouble(), target.toDouble(), unit, decimals))
    }
}

/** Longest run of consecutive dates for which [predicate] holds. */
fun <T> bestRun(days: Map<LocalDate, T>, predicate: (T) -> Boolean): Int {
    var best = 0
    var current = 0
    var previous: LocalDate? = null
    days.keys.sorted().forEach { date ->
        current = when {
            !predicate(days.getValue(date)) -> 0
            previous?.plusDays(1) == date -> current + 1
            else -> 1
        }
        previous = date
        best = max(best, current)
    }
    return best
}

/** Consecutive days ending today (or yesterday, if today doesn't count yet) for which [met] holds. */
fun currentRun(today: LocalDate, met: (LocalDate) -> Boolean): Int {
    var date = if (met(today)) today else today.minusDays(1)
    var streak = 0
    while (met(date)) {
        streak++
        date = date.minusDays(1)
    }
    return streak
}

/**
 * Habitica-inspired rules. Everything is recomputed from Health Connect history,
 * so the numbers are deterministic and can't drift.
 *
 * XP per day: 1 per 100 steps (max 200) + 2 per exercise minute (max 240)
 *             + 50 if the daily goal is met + 20 for a night of 7 h+ sleep.
 * Daily goal: steps >= step goal OR >= 30 exercise minutes.
 * Weekly goal: daily goal met on >= 4 days of a Monday–Sunday week.
 */
object Gamification {
    const val DEFAULT_STEP_GOAL = 8000
    const val EXERCISE_GOAL_MINUTES = 30
    const val GOAL_BONUS_XP = 50
    const val SLEEP_BONUS_XP = 20
    const val GOOD_SLEEP_MINUTES = 7 * 60
    const val GOAL_DAYS_PER_WEEK = 4
    const val TEAM_WEEKLY_STEP_GOAL = 120_000L

    fun goalMet(day: DayStats, stepGoal: Int): Boolean =
        day.steps >= stepGoal || day.exerciseMinutes >= EXERCISE_GOAL_MINUTES

    fun goodSleep(day: DayStats): Boolean = (day.sleep?.asleepMinutes ?: 0) >= GOOD_SLEEP_MINUTES

    fun xpForDay(day: DayStats, stepGoal: Int): Int =
        (min(day.steps / 100, 200L) + min(day.exerciseMinutes * 2, 240L)).toInt() +
            (if (goalMet(day, stepGoal)) GOAL_BONUS_XP else 0) +
            (if (goodSleep(day)) SLEEP_BONUS_XP else 0)

    /** Total XP needed to reach [level]: 0, 250, 750, 1500, 2500, … */
    fun totalXpForLevel(level: Int): Int = 125 * (level - 1) * level

    fun levelFor(xp: Int): Int {
        var level = 1
        while (totalXpForLevel(level + 1) <= xp) level++
        return level
    }

    fun levelTitle(level: Int): String = when {
        level < 3 -> "Диванный картофель 🥔"
        level < 5 -> "Прогульщик 🚶"
        level < 8 -> "Ходок 👟"
        level < 12 -> "Бегунок 🏃"
        level < 17 -> "Бегун ⚡"
        level < 23 -> "Атлет 💪"
        level < 30 -> "Чемпион 🏆"
        else -> "Легендарная сова 🦉"
    }

    /**
     * 0–100. Duration counts 70 % (7–9 h asleep = full marks), restorative sleep 30 %
     * (deep + REM >= 40 % of sleep = full marks), minus up to 10 for > 1 h awake.
     * Without stage data the score is based on duration only.
     */
    fun sleepScore(night: SleepNight): Int {
        val hours = night.asleepMinutes / 60.0
        val duration = when {
            hours < 7 -> hours / 7
            hours <= 9 -> 1.0
            else -> max(0.0, 1 - (hours - 9) / 3)
        }
        if (!night.hasStages || night.asleepMinutes == 0L) return (duration * 100).roundToInt()
        val restorative = (night.deepMinutes + night.remMinutes).toDouble() / night.asleepMinutes
        val quality = min(restorative / 0.4, 1.0)
        val awakePenalty = min(night.awakeMinutes / 60.0, 1.0) * 10
        return (duration * 70 + quality * 30 - awakePenalty).roundToInt().coerceIn(0, 100)
    }

    fun sleepLabel(score: Int): String = when {
        score >= 85 -> "отлично"
        score >= 70 -> "хорошо"
        score >= 50 -> "средне"
        else -> "плохо"
    }

    fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Consecutive goal days ending today (or yesterday, if today's goal isn't met yet). */
    fun dailyStreak(days: Map<LocalDate, DayStats>, today: LocalDate, stepGoal: Int): Int =
        currentRun(today) { d -> days[d]?.let { goalMet(it, stepGoal) } == true }

    fun bestDailyStreak(days: Map<LocalDate, DayStats>, stepGoal: Int): Int = bestRun(days) { goalMet(it, stepGoal) }

    private fun goalDaysInWeek(days: Map<LocalDate, DayStats>, monday: LocalDate, stepGoal: Int): Int =
        (0L..6L).count { days[monday.plusDays(it)]?.let { d -> goalMet(d, stepGoal) } == true }

    private fun weekDone(days: Map<LocalDate, DayStats>, monday: LocalDate, stepGoal: Int): Boolean =
        goalDaysInWeek(days, monday, stepGoal) >= GOAL_DAYS_PER_WEEK

    /** Consecutive completed weeks; the current week counts once it's completed. */
    fun weeklyStreak(days: Map<LocalDate, DayStats>, today: LocalDate, stepGoal: Int): Int {
        val current = weekStart(today)
        var monday = if (weekDone(days, current, stepGoal)) current else current.minusWeeks(1)
        var streak = 0
        while (weekDone(days, monday, stepGoal)) {
            streak++
            monday = monday.minusWeeks(1)
        }
        return streak
    }

    private fun bestWeeklyStreak(days: Map<LocalDate, DayStats>, stepGoal: Int): Int {
        val first = days.keys.minOrNull() ?: return 0
        val last = days.keys.max()
        var monday = weekStart(first)
        var best = 0
        var current = 0
        while (!monday.isAfter(last)) {
            current = if (weekDone(days, monday, stepGoal)) current + 1 else 0
            best = max(best, current)
            monday = monday.plusWeeks(1)
        }
        return best
    }

    fun achievements(days: List<DayStats>, stepGoal: Int, level: Int, xp: Int): List<Achievement> {
        val byDate = days.associateBy { it.date }
        val sorted = days.sortedBy { it.date }
        val goal = { d: DayStats -> goalMet(d, stepGoal) }

        val maxSteps = days.maxOfOrNull { it.steps } ?: 0L
        val totalSteps = days.sumOf { it.steps }
        val maxActive = days.maxOfOrNull { it.activeKcal } ?: 0
        val totalActive = days.sumOf { it.activeKcal }
        val maxExercise = days.maxOfOrNull { it.exerciseMinutes } ?: 0L
        val totalExerciseHours = days.sumOf { it.exerciseMinutes } / 60.0
        val workoutDays = days.count { it.exerciseMinutes > 0 }
        val goalDays = days.count(goal)
        val bestStreak = bestDailyStreak(byDate, stepGoal)
        val bestWeekly = bestWeeklyStreak(byDate, stepGoal)
        val perfectWeeks = sorted.map { weekStart(it.date) }.distinct().count { goalDaysInWeek(byDate, it, stepGoal) == 7 }
        val weekendWarrior = days.count { d ->
            d.date.dayOfWeek == DayOfWeek.SATURDAY && goal(d) && byDate[d.date.plusDays(1)]?.let(goal) == true
        }
        val comebacks = sorted.withIndex().count { (i, d) -> i >= 3 && goal(d) && (1..3).all { !goal(sorted[i - it]) } }
        val nights = days.mapNotNull { it.sleep }
        val nightsTracked = nights.size
        val goodNights = nights.count { it.asleepMinutes >= GOOD_SLEEP_MINUTES }
        val bestSleepRun = bestRun(byDate) { goodSleep(it) }
        val bestScore = nights.maxOfOrNull { it.score } ?: 0
        val excellentNights = nights.count { it.score >= 85 }
        val maxDeepHours = (nights.maxOfOrNull { it.deepMinutes } ?: 0L) / 60.0
        val earlyNights = nights.count { it.start.atZone(ZoneId.systemDefault()).toLocalTime().hour in 20..22 }
        val allRound = days.count { it.steps >= stepGoal && it.exerciseMinutes >= EXERCISE_GOAL_MINUTES && goodSleep(it) }

        val b = AchievementBuilder()
        val steps = "Шаги"
        b.add(steps, "👟", "Разминка", "5 000 шагов за день", maxSteps, 5_000, "шагов")
        b.add(steps, "🔟", "Клуб 10 000", "10 000 шагов за день", maxSteps, 10_000, "шагов")
        b.add(steps, "🚶", "Странник", "15 000 шагов за день", maxSteps, 15_000, "шагов")
        b.add(steps, "🚀", "Скороход", "20 000 шагов за день", maxSteps, 20_000, "шагов")
        b.add(steps, "🧭", "Исследователь", "25 000 шагов за день", maxSteps, 25_000, "шагов")
        b.add(steps, "🌪️", "Неудержимый", "30 000 шагов за день", maxSteps, 30_000, "шагов")
        b.add(steps, "🦿", "Железные ноги", "40 000 шагов за день", maxSteps, 40_000, "шагов")
        b.add(steps, "📈", "Набираю ход", "50 000 шагов всего", totalSteps, 50_000, "шагов")
        b.add(steps, "💯", "Сто тысяч", "100 000 шагов всего", totalSteps, 100_000, "шагов")
        b.add(steps, "🏙️", "Городской ходок", "250 000 шагов всего", totalSteps, 250_000, "шагов")
        b.add(steps, "🛣️", "Полмиллиона", "500 000 шагов всего", totalSteps, 500_000, "шагов")
        b.add(steps, "💰", "Миллионер", "1 000 000 шагов всего", totalSteps, 1_000_000, "шагов")
        b.add(steps, "💎", "Дважды миллионер", "2 000 000 шагов всего", totalSteps, 2_000_000, "шагов")
        b.add(steps, "🦉", "Легендарная сова", "5 000 000 шагов всего", totalSteps, 5_000_000, "шагов")


        val workouts = "Тренировки"
        b.add(workouts, "🏋️", "Первая тренировка", "Любая тренировка", workoutDays, 1, "дн.")
        b.add(workouts, "⏱️", "Полчаса силы", "30 минут тренировки за день", maxExercise, 30, "мин")
        b.add(workouts, "⌛", "Целый час", "60 минут тренировки за день", maxExercise, 60, "мин")
        b.add(workouts, "🔋", "Выносливость", "90 минут тренировки за день", maxExercise, 90, "мин")
        b.add(workouts, "🦾", "Режим зверя", "120 минут тренировки за день", maxExercise, 120, "мин")
        b.add(workouts, "📆", "Регулярность", "Тренировки в 5 разных дней", workoutDays, 5, "дн.")
        b.add(workouts, "🗓️", "Привычка", "Тренировки в 10 разных дней", workoutDays, 10, "дн.")
        b.add(workouts, "🎖️", "Преданность", "Тренировки в 25 разных дней", workoutDays, 25, "дн.")
        b.add(workouts, "🏆", "Качок", "Тренировки в 50 разных дней", workoutDays, 50, "дн.")
        b.add(workouts, "👑", "Центурион", "Тренировки в 100 разных дней", workoutDays, 100, "дн.")
        b.add(workouts, "🔟", "10 часов", "10 часов тренировок всего", totalExerciseHours, 10, "ч", 1)
        b.add(workouts, "5️⃣", "50 часов", "50 часов тренировок всего", totalExerciseHours, 50, "ч", 1)
        b.add(workouts, "💪", "100 часов", "100 часов тренировок всего", totalExerciseHours, 100, "ч", 1)

        val burn = "Сожжённые калории"
        b.add(burn, "🔥", "Разогрев", "300 активных ккал за день", maxActive, 300, "ккал")
        b.add(burn, "♨️", "Печка", "500 активных ккал за день", maxActive, 500, "ккал")
        b.add(burn, "🌋", "Вулкан", "800 активных ккал за день", maxActive, 800, "ккал")
        b.add(burn, "☀️", "Сверхновая", "1 000 активных ккал за день", maxActive, 1_000, "ккал")
        b.add(burn, "🍕", "Сжёг пиццу-вечеринку", "10 000 активных ккал всего", totalActive, 10_000, "ккал")
        b.add(burn, "🍔", "Гроза бургеров", "50 000 активных ккал всего", totalActive, 50_000, "ккал")
        b.add(burn, "🎂", "Уничтожитель тортов", "100 000 активных ккал всего", totalActive, 100_000, "ккал")

        val consistency = "Постоянство"
        b.add(consistency, "🎯", "Первая цель", "Выполнить дневную цель", goalDays, 1, "дн.")
        b.add(consistency, "✅", "Десять удачных дней", "Цель выполнена 10 дней", goalDays, 10, "дн.")
        b.add(consistency, "📅", "Месяц побед", "Цель выполнена 30 дней", goalDays, 30, "дн.")
        b.add(consistency, "🏵️", "Сто побед", "Цель выполнена 100 дней", goalDays, 100, "дн.")
        b.add(consistency, "🌟", "Двести побед", "Цель выполнена 200 дней", goalDays, 200, "дн.")
        b.add(consistency, "🗿", "Год побед", "Цель выполнена 365 дней", goalDays, 365, "дн.")
        b.add(consistency, "🔥", "В ударе", "Серия 3 дня подряд", bestStreak, 3, "дн.")
        b.add(consistency, "☄️", "Воин недели", "Серия 7 дней подряд", bestStreak, 7, "дн.")
        b.add(consistency, "⚡", "Две недели силы", "Серия 14 дней подряд", bestStreak, 14, "дн.")
        b.add(consistency, "🌕", "Лунная походка", "Серия 30 дней подряд", bestStreak, 30, "дн.")
        b.add(consistency, "🛡️", "Железная воля", "Серия 60 дней подряд", bestStreak, 60, "дн.")
        b.add(consistency, "🐉", "Драконья серия", "Серия 100 дней подряд", bestStreak, 100, "дн.")
        b.add(consistency, "📆", "Две хорошие недели", "2 недели подряд (4+ дня с целью)", bestWeekly, 2, "нед.")
        b.add(consistency, "🗓️", "Месяц в форме", "4 недели подряд", bestWeekly, 4, "нед.")
        b.add(consistency, "🌱", "Два месяца в форме", "8 недель подряд", bestWeekly, 8, "нед.")
        b.add(consistency, "🌳", "Квартал в форме", "12 недель подряд", bestWeekly, 12, "нед.")
        b.add(consistency, "🏔️", "Полгода в форме", "26 недель подряд", bestWeekly, 26, "нед.")
        b.add(consistency, "🪐", "Год в форме", "52 недели подряд", bestWeekly, 52, "нед.")
        b.add(consistency, "💎", "Идеальная неделя", "Цель все 7 дней недели", perfectWeeks, 1, "нед.")
        b.add(consistency, "💠", "Идеальный месяц", "4 идеальные недели", perfectWeeks, 4, "нед.")
        b.add(consistency, "🎉", "Воин выходных", "Цель в субботу и воскресенье", weekendWarrior, 1, "вых.")
        b.add(consistency, "🥳", "Легенда выходных", "5 выходных с целью оба дня", weekendWarrior, 5, "вых.")
        b.add(consistency, "🔄", "Возвращение", "Цель после 3+ дней перерыва", comebacks, 1)
        b.add(consistency, "🌈", "Универсал", "Шаги + 30 мин тренировки + 7 ч сна за один день", allRound, 1, "дн.")

        val sleep = "Сон"
        b.add(sleep, "🛏️", "Первая ночь", "Записать сон", nightsTracked, 1, "ноч.")
        b.add(sleep, "😴", "Выспался", "Спать 7+ часов", goodNights, 1, "ноч.")
        b.add(sleep, "🌙", "Десять хороших ночей", "10 ночей по 7+ часов", goodNights, 10, "ноч.")
        b.add(sleep, "🌛", "Пятьдесят хороших ночей", "50 ночей по 7+ часов", goodNights, 50, "ноч.")
        b.add(sleep, "💤", "Серия сна", "7 ночей подряд по 7+ часов", bestSleepRun, 7, "ноч.")
        b.add(sleep, "🛌", "Мастер сна", "30 ночей подряд по 7+ часов", bestSleepRun, 30, "ноч.")
        b.add(sleep, "⭐", "Отличная ночь", "Оценка сна 85+", bestScore, 85)
        b.add(sleep, "🌠", "Десять отличных ночей", "10 ночей с оценкой 85+", excellentNights, 10, "ноч.")
        b.add(sleep, "💯", "Идеальная ночь", "Оценка сна 95+", bestScore, 95)
        b.add(sleep, "🐋", "Глубоководный", "2 часа глубокого сна за ночь", maxDeepHours, 2, "ч", 1)
        b.add(sleep, "🐓", "Рано в кровать", "Уснуть до 23:00 — 10 раз", earlyNights, 10, "ноч.")
        b.add(sleep, "📓", "Дневник сна", "30 записанных ночей", nightsTracked, 30, "ноч.")

        val levels = "Уровни"
        b.add(levels, "⭐", "Уровень 5", "Достичь 5 уровня", level, 5)
        b.add(levels, "🌟", "Уровень 10", "Достичь 10 уровня", level, 10)
        b.add(levels, "✨", "Уровень 15", "Достичь 15 уровня", level, 15)
        b.add(levels, "💫", "Уровень 20", "Достичь 20 уровня", level, 20)
        b.add(levels, "🏆", "Уровень 25", "Достичь 25 уровня", level, 25)
        b.add(levels, "🦉", "Уровень 30", "Достичь 30 уровня", level, 30)
        b.add(levels, "🎓", "10 000 XP", "Заработать 10 000 XP", xp, 10_000, "XP")
        b.add(levels, "🧙", "50 000 XP", "Заработать 50 000 XP", xp, 50_000, "XP")
        return b.list
    }
}
