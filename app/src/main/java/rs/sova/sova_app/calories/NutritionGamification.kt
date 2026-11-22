package rs.sova.sova_app.calories

import rs.sova.sova_app.activity.Achievement
import rs.sova.sova_app.activity.AchievementBuilder
import rs.sova.sova_app.activity.Gamification
import rs.sova.sova_app.activity.bestRun
import rs.sova.sova_app.activity.currentRun
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

/** Daily nutrition summary, stored in meals/{uid}/days/{date}. */
data class NutritionDay(
    val date: LocalDate,
    val eaten: Int,
    val protein: Int,
    val carbs: Int,
    val fat: Int,
    /** Active kcal burned (Health Connect), null if unknown. */
    val burned: Int?,
    val target: Int,
    val proteinGoal: Int,
    val entries: Int,
    val foods: List<String>,
    val vegFruitGrams: Int,
    val breakfast: Boolean,
) {
    val budget: Int get() = target + (burned ?: 0)

    companion object {
        fun from(date: LocalDate, list: List<FoodEntry>, burned: Int?, target: Int, proteinGoal: Int) = NutritionDay(
            date = date,
            eaten = list.sumOf { it.calories }.roundToInt(),
            protein = list.sumOf { it.protein }.roundToInt(),
            carbs = list.sumOf { it.carbs }.roundToInt(),
            fat = list.sumOf { it.fat }.roundToInt(),
            burned = burned,
            target = target,
            proteinGoal = proteinGoal,
            entries = list.size,
            foods = list.map { it.foodId.ifEmpty { it.foodName } }.distinct(),
            vegFruitGrams = list.filter {
                FoodDatabase.find(it.foodId)?.category in setOf(FoodDatabase.VEG, FoodDatabase.FRUIT)
            }.sumOf { it.grams }.roundToInt(),
            breakfast = list.any { it.mealType == MealType.Breakfast },
        )
    }
}

data class NutritionProgress(
    val xp: Int,
    val level: Int,
    val levelTitle: String,
    val xpIntoLevel: Int,
    val xpLevelSpan: Int,
    val logStreak: Int,
    val goalStreak: Int,
    val weekGoalDays: Int,
    val achievements: List<Achievement>,
)

/**
 * Calorie-tracking game, same spirit as the activity one.
 * A day counts as "logged" with >= 2 entries; the goal is met when you ate between 60 % of
 * your goal and your budget (goal + burned). XP: +10 logged, +40 goal, +20 protein, +15 for 400 g+ veg/fruit.
 */
object NutritionGamification {
    const val TEAM_WEEKLY_GOAL_DAYS = 10
    private const val VEG_FRUIT_GOAL = 400

    fun logged(d: NutritionDay) = d.entries >= 2
    fun goalMet(d: NutritionDay) = logged(d) && d.eaten <= d.budget && d.eaten >= d.target * 0.6
    fun proteinMet(d: NutritionDay) = logged(d) && d.protein >= d.proteinGoal
    fun vegMet(d: NutritionDay) = d.vegFruitGrams >= VEG_FRUIT_GOAL

    fun xpForDay(d: NutritionDay): Int =
        (if (logged(d)) 10 else 0) + (if (goalMet(d)) 40 else 0) + (if (proteinMet(d)) 20 else 0) + (if (vegMet(d)) 15 else 0)

    fun levelTitle(level: Int): String = when {
        level < 3 -> "Голодный совёнок 🐣"
        level < 5 -> "Любитель перекусов 🥪"
        level < 8 -> "Домашний повар 🍳"
        level < 12 -> "Знаток рациона 🥗"
        level < 17 -> "Мастер баланса ⚖️"
        level < 23 -> "Шеф-повар 👨‍🍳"
        level < 30 -> "Гуру питания 🧘"
        else -> "Мудрая сова 🦉"
    }

    fun progress(days: List<NutritionDay>, today: LocalDate = LocalDate.now()): NutritionProgress {
        val byDate = days.associateBy { it.date }
        val xp = days.sumOf { xpForDay(it) }
        val level = Gamification.levelFor(xp)
        val levelStart = Gamification.totalXpForLevel(level)
        val weekStart = Gamification.weekStart(today)
        return NutritionProgress(
            xp = xp,
            level = level,
            levelTitle = levelTitle(level),
            xpIntoLevel = xp - levelStart,
            xpLevelSpan = Gamification.totalXpForLevel(level + 1) - levelStart,
            logStreak = currentRun(today) { byDate[it]?.let(::logged) == true },
            goalStreak = currentRun(today) { byDate[it]?.let(::goalMet) == true },
            weekGoalDays = days.count { !it.date.isBefore(weekStart) && goalMet(it) },
            achievements = achievements(days, level, xp),
        )
    }

    private fun achievements(days: List<NutritionDay>, level: Int, xp: Int): List<Achievement> {
        val byDate = days.associateBy { it.date }
        val loggedDays = days.count(::logged)
        val goalDays = days.count(::goalMet)
        val proteinDays = days.count(::proteinMet)
        val vegDays = days.count(::vegMet)
        val bestLog = bestRun(byDate, ::logged)
        val bestGoal = bestRun(byDate, ::goalMet)
        val breakfasts = days.count { it.breakfast }
        val distinctFoods = days.flatMap { it.foods }.toSet().size
        val maxFoodsInDay = days.maxOfOrNull { it.foods.size } ?: 0
        val perfectWeeks = days.map { Gamification.weekStart(it.date) }.distinct()
            .count { monday -> (0L..6L).all { byDate[monday.plusDays(it)]?.let(::goalMet) == true } }
        val balanced = days.count { goalMet(it) && proteinMet(it) && vegMet(it) }
        val weekendGoal = days.count { d ->
            d.date.dayOfWeek == DayOfWeek.SATURDAY && goalMet(d) && byDate[d.date.plusDays(1)]?.let(::goalMet) == true
        }

        val b = AchievementBuilder()
        val diary = "Дневник"
        b.add(diary, "📝", "Первая запись", "Записать питание за день", loggedDays, 1, "дн.")
        b.add(diary, "📒", "Неделя записей", "7 дней с записями", loggedDays, 7, "дн.")
        b.add(diary, "📚", "Месяц записей", "30 дней с записями", loggedDays, 30, "дн.")
        b.add(diary, "🗄️", "Летописец", "100 дней с записями", loggedDays, 100, "дн.")
        b.add(diary, "📜", "Год записей", "365 дней с записями", loggedDays, 365, "дн.")
        b.add(diary, "🔥", "Три дня подряд", "Записи 3 дня подряд", bestLog, 3, "дн.")
        b.add(diary, "☄️", "Неделя подряд", "Записи 7 дней подряд", bestLog, 7, "дн.")
        b.add(diary, "⚡", "Две недели подряд", "Записи 14 дней подряд", bestLog, 14, "дн.")
        b.add(diary, "🌕", "Месяц подряд", "Записи 30 дней подряд", bestLog, 30, "дн.")
        b.add(diary, "🐉", "100 дней подряд", "Записи 100 дней подряд", bestLog, 100, "дн.")
        b.add(diary, "🍳", "Завтрак чемпиона", "Записать завтрак 10 раз", breakfasts, 10, "дн.")
        b.add(diary, "🥞", "Завтрак — святое", "Записать завтрак 50 раз", breakfasts, 50, "дн.")

        val goal = "Цель по калориям"
        b.add(goal, "🎯", "В рамках", "День в пределах цели", goalDays, 1, "дн.")
        b.add(goal, "✅", "Десять точных дней", "10 дней в пределах цели", goalDays, 10, "дн.")
        b.add(goal, "🏅", "Месяц точности", "30 дней в пределах цели", goalDays, 30, "дн.")
        b.add(goal, "🏆", "Сотня", "100 дней в пределах цели", goalDays, 100, "дн.")
        b.add(goal, "🔥", "Три в цель", "3 дня подряд в пределах цели", bestGoal, 3, "дн.")
        b.add(goal, "💫", "Неделя в цель", "7 дней подряд в пределах цели", bestGoal, 7, "дн.")
        b.add(goal, "🌟", "Две недели в цель", "14 дней подряд в пределах цели", bestGoal, 14, "дн.")
        b.add(goal, "👑", "Месяц в цель", "30 дней подряд в пределах цели", bestGoal, 30, "дн.")
        b.add(goal, "💎", "Идеальная неделя", "Цель все 7 дней недели", perfectWeeks, 1, "нед.")
        b.add(goal, "🎉", "Выходные под контролем", "Цель в субботу и воскресенье", weekendGoal, 1, "вых.")

        val quality = "Качество питания"
        b.add(quality, "💪", "Белковый день", "Выполнить цель по белку", proteinDays, 1, "дн.")
        b.add(quality, "🥩", "Белковая неделя", "10 дней с целью по белку", proteinDays, 10, "дн.")
        b.add(quality, "🦾", "Протеиновый мастер", "50 дней с целью по белку", proteinDays, 50, "дн.")
        b.add(quality, "🥦", "Витаминный день", "400 г+ овощей и фруктов", vegDays, 1, "дн.")
        b.add(quality, "🥕", "Огородник", "10 дней с 400 г+ овощей и фруктов", vegDays, 10, "дн.")
        b.add(quality, "🌽", "Фермер", "50 дней с 400 г+ овощей и фруктов", vegDays, 50, "дн.")
        b.add(quality, "⚖️", "Идеальный баланс", "Цель + белок + 400 г овощей за день", balanced, 1, "дн.")
        b.add(quality, "🧘", "Мастер баланса", "10 сбалансированных дней", balanced, 10, "дн.")
        b.add(quality, "🌈", "Разнообразие", "10 разных продуктов", distinctFoods, 10)
        b.add(quality, "🍱", "Гурман", "50 разных продуктов", distinctFoods, 50)
        b.add(quality, "🌍", "Кулинарный путешественник", "100 разных продуктов", distinctFoods, 100)
        b.add(quality, "🥗", "Пёстрая тарелка", "8 разных продуктов за день", maxFoodsInDay, 8)

        val levels = "Уровни"
        b.add(levels, "⭐", "Уровень 5", "Достичь 5 уровня питания", level, 5)
        b.add(levels, "🌟", "Уровень 10", "Достичь 10 уровня питания", level, 10)
        b.add(levels, "✨", "Уровень 20", "Достичь 20 уровня питания", level, 20)
        b.add(levels, "🦉", "Уровень 30", "Достичь 30 уровня питания", level, 30)
        b.add(levels, "🎓", "5 000 XP", "Заработать 5 000 XP питания", xp, 5_000, "XP")
        return b.list
    }
}
