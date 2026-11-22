package rs.sova.sova_app.calories

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import rs.sova.sova_app.activity.HealthRepository
import rs.sova.sova_app.auth.AuthRepository
import rs.sova.sova_app.profile.ProfileRepository
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date

data class CaloriesUiState(
    val date: LocalDate = LocalDate.now(),
    val myUid: String = "",
    /** Whose diary is shown (me or partner). */
    val viewedUid: String = "",
    val entries: List<FoodEntry> = emptyList(),
    val goals: NutritionGoals = NutritionGoals(MealsRepository.DEFAULT_TARGET, MealsRepository.DEFAULT_PROTEIN, true),
    /** Active calories burned that day (Health Connect for me, the day summary for the partner). */
    val burned: Int? = null,
    val customFoods: List<Food> = emptyList(),
    val recentFoods: List<Food> = emptyList(),
    val error: String? = null,
    val partnerUid: String? = null,
    val myDays: Map<LocalDate, NutritionDay> = emptyMap(),
    val partnerDays: Map<LocalDate, NutritionDay> = emptyMap(),
    val myProgress: NutritionProgress? = null,
    val partnerProgress: NutritionProgress? = null,
) {
    val isMe: Boolean get() = viewedUid == myUid
    val target: Int get() = goals.target
    val eaten: Int get() = entries.sumOf { it.calories }.toInt()
    val left: Int get() = target - eaten + (burned ?: 0)
    val protein: Int get() = entries.sumOf { it.protein }.toInt()
    val carbs: Int get() = entries.sumOf { it.carbs }.toInt()
    val fat: Int get() = entries.sumOf { it.fat }.toInt()
    val isToday: Boolean get() = date == LocalDate.now()
    val progress: NutritionProgress? get() = if (isMe) myProgress else partnerProgress
    fun entriesFor(type: MealType) = entries.filter { it.mealType == type }
    fun daysOf(uid: String) = if (uid == myUid) myDays else partnerDays
}

@OptIn(ExperimentalCoroutinesApi::class)
class CaloriesViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = MealsRepository()
    private val shopping = rs.sova.sova_app.shopping.ShoppingRepository()
    private val health = HealthRepository(application)
    private val auth = AuthRepository()
    private val profiles = ProfileRepository()

    private val myUid = auth.currentUser?.uid.orEmpty()
    private val date = MutableStateFlow(LocalDate.now())
    private val viewed = MutableStateFlow(myUid)
    private val burned = MutableStateFlow<Int?>(null)
    private val error = MutableStateFlow<String?>(null)

    private val partnerUid = profiles.observeAll()
        .map { all -> all.keys.firstOrNull { it != myUid } }
        .onStart { emit(null) }
        .catch { emit(null) }
        .distinctUntilChanged()

    private val entries = combine(viewed, date) { u, d -> u to d }.flatMapLatest { (u, d) ->
        if (u.isEmpty()) flowOf(emptyList()) else repository.observeDay(u, d).catch {
            error.value = it.localizedMessage
            emit(emptyList())
        }
    }
    private val viewedGoals = viewed.flatMapLatest { u ->
        if (u.isEmpty()) flowOf(CaloriesUiState().goals) else repository.observeGoals(u)
    }
    private val myGoals = if (myUid.isEmpty()) flowOf(CaloriesUiState().goals) else repository.observeGoals(myUid)
    private val myDays = (if (myUid.isEmpty()) flowOf(emptyList()) else repository.observeDays(myUid))
        .map { list -> list.associateBy { it.date } }
        .onStart { emit(emptyMap()) }
    private val partnerDays = partnerUid.flatMapLatest { u ->
        if (u == null) flowOf(emptyList()) else repository.observeDays(u).catch { emit(emptyList()) }
    }.map { list -> list.associateBy { it.date } }.onStart { emit(emptyMap()) }

    private val customFoods = repository.observeCustomFoods().onStart { emit(emptyList()) }.catch { emit(emptyList()) }
    private val recentEntries = if (myUid.isEmpty()) flowOf(emptyList()) else
        repository.observeRecent(myUid).onStart { emit(emptyList()) }.catch { emit(emptyList()) }

    private val progress = combine(myDays, partnerDays, partnerUid) { mine, theirs, partner ->
        Triple(
            mine.takeIf { it.isNotEmpty() }?.let { NutritionGamification.progress(it.values.toList()) },
            theirs.takeIf { it.isNotEmpty() }?.let { NutritionGamification.progress(it.values.toList()) },
            partner,
        )
    }

    private val main = combine(date, viewed, entries, viewedGoals, burned) { d, v, e, g, b ->
        CaloriesUiState(date = d, myUid = myUid, viewedUid = v, entries = e, goals = g, burned = b)
    }

    val uiState: StateFlow<CaloriesUiState> = combine(main, customFoods, recentEntries, error, combine(myDays, partnerDays, progress) { a, b, c -> Triple(a, b, c) }) { state, custom, recent, err, (mine, theirs, prog) ->
        state.copy(
            customFoods = custom,
            recentFoods = recentFoods(recent, custom),
            error = err,
            burned = if (state.isMe) state.burned else theirs[state.date]?.burned,
            myDays = mine,
            partnerDays = theirs,
            myProgress = prog.first,
            partnerProgress = prog.second,
            partnerUid = prog.third,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CaloriesUiState(myUid = myUid, viewedUid = myUid))

    init {
        if (myUid.isNotEmpty()) {
            // One-time summary backfill for entries logged before day summaries existed.
            viewModelScope.launch {
                val goals = myGoals.first()
                if (!goals.daysBackfilled) runCatching { repository.backfillDays(myUid, goals) }
            }
            // Keep my day summary (used for history, gamification and the partner's view) in sync.
            viewModelScope.launch {
                combine(date.flatMapLatest { d -> repository.observeDay(myUid, d).map { d to it } }, burned, myGoals, myDays) { (d, list), b, g, days ->
                    val existing = days[d]
                    if (list.isEmpty() && existing == null) return@combine
                    val summary = NutritionDay.from(d, list, b ?: existing?.burned, g.target, g.proteinGoal)
                    if (summary != existing) repository.writeDay(myUid, summary)
                }.catch { }.collect { }
            }
        }
    }

    // ---------- Recipe suggestions ----------

    /** Per day and meal: how many times «Другой вариант» was tapped (shared in Firestore). */
    private val swaps: StateFlow<Map<Pair<LocalDate, MealType>, Int>> = repository.observeSwaps()
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Suggested menu for the selected day (same for both of us). */
    val menu: StateFlow<Map<MealType, Recipe>> = combine(date, swaps) { d, s ->
        MealPlanner.dayMenu(d, MealType.entries.associateWith { s[d to it] ?: 0 })
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _notice = MutableStateFlow<String?>(null)
    /** Short confirmation shown after adding to the shopping list or diary. */
    val notice: StateFlow<String?> = _notice
    fun dismissNotice() { _notice.value = null }

    /** All swaps, so the week planner shows the same recipes as the daily menu. */
    val recipeSwaps: StateFlow<Map<Pair<LocalDate, MealType>, Int>> = swaps

    fun swapRecipe(type: MealType) = swapRecipe(date.value, type)

    fun swapRecipe(day: LocalDate, type: MealType) {
        repository.setSwap(day, type, (swaps.value[day to type] ?: 0) + 1).reportFailure()
    }

    /** Ticks/adds every ingredient of [recipes] on the shared «Купить» list. */
    fun addToShopping(recipes: List<Recipe>, servings: Int) {
        val needs = RecipeShopping.needsFor(recipes, servings)
        viewModelScope.launch {
            _notice.value = try {
                val added = shopping.markNeeded(needs)
                "🛒 ${needs.size} продукт(ов) в списке «Купить»" + if (added > 0) " (новых: $added)" else ""
            } catch (e: Exception) {
                "Не удалось добавить в покупки: ${e.localizedMessage}"
            }
        }
    }

    /** Logs one serving of [recipe] (each ingredient) into my diary for the selected day. */
    fun logRecipe(recipe: Recipe) {
        if (myUid.isEmpty()) return
        val eatenAt = eatenAtFor(recipe.mealType)
        recipe.ingredients.forEach { ing ->
            val food = ing.food ?: return@forEach
            repository.saveEntry(myUid, FoodEntry.of(food, ing.grams, recipe.mealType, eatenAt)).reportFailure()
        }
        _notice.value = "📝 «${recipe.name}» записан в ${recipe.mealType.label.lowercase()}"
    }

    /** Re-reads calories burned for the selected day (called on resume and when the day changes). */
    private var lastBurnedRead: Pair<LocalDate, Long>? = null

    fun refreshBurned() {
        // Health Connect rate-limits apps: re-read at most once a minute per day shown.
        val now = System.currentTimeMillis()
        lastBurnedRead?.let { (d, at) -> if (d == date.value && now - at < 60_000) return }
        lastBurnedRead = date.value to now
        viewModelScope.launch {
            burned.value = try {
                // Bounded: some phones freeze Health Connect and the call would never return.
                kotlinx.coroutines.withTimeoutOrNull(10_000L) { health.activeCalories(date.value) }
            } catch (e: Exception) {
                null
            }
        }
    }

    fun view(uid: String) { viewed.value = uid }

    fun previousDay() {
        date.value = date.value.minusDays(1)
        refreshBurned()
    }

    fun nextDay() {
        if (date.value < LocalDate.now()) {
            date.value = date.value.plusDays(1)
            refreshBurned()
        }
    }

    fun dismissError() { error.value = null }

    fun add(food: Food, grams: Double, mealType: MealType) {
        if (myUid.isEmpty()) return
        repository.saveEntry(myUid, FoodEntry.of(food, grams, mealType, eatenAtFor(mealType))).reportFailure()
    }

    fun update(entry: FoodEntry) = repository.saveEntry(myUid, entry).reportFailure()
    fun delete(entry: FoodEntry) = repository.deleteEntry(myUid, entry.id).reportFailure()

    fun setGoals(kcal: Int, protein: Int) =
        repository.setGoals(myUid, kcal.coerceIn(800, 6000), protein.coerceIn(20, 300)).reportFailure()

    fun saveCustomFood(food: Food) = repository.saveCustomFood(food).reportFailure()
    fun deleteCustomFood(food: Food) = repository.deleteCustomFood(food).reportFailure()

    /** Entries of any person/day, for the history day view. */
    fun observeEntries(uid: String, day: LocalDate) = repository.observeDay(uid, day).catch { emit(emptyList()) }

    /** Now for today; a typical time for that meal when back-filling a past day. */
    private fun eatenAtFor(mealType: MealType): Date {
        val d = date.value
        val dateTime = if (d == LocalDate.now()) {
            LocalDateTime.now()
        } else {
            d.atTime(
                when (mealType) {
                    MealType.Breakfast -> LocalTime.of(8, 0)
                    MealType.Lunch -> LocalTime.of(13, 0)
                    MealType.Dinner -> LocalTime.of(19, 0)
                    MealType.Snack -> LocalTime.of(16, 0)
                }
            )
        }
        return Date.from(dateTime.atZone(ZoneId.systemDefault()).toInstant())
    }

    private fun recentFoods(recent: List<FoodEntry>, custom: List<Food>): List<Food> {
        val known = (FoodDatabase.foods + custom).associateBy { it.id }
        return recent.distinctBy { it.foodId.ifEmpty { it.foodName } }.take(25).map { e ->
            known[e.foodId] ?: Food(
                id = e.foodId, name = e.foodName, category = "Недавние",
                kcal = e.kcalPer100, protein = e.proteinPer100, carbs = e.carbsPer100, fat = e.fatPer100,
            )
        }
    }

    private fun Task<*>.reportFailure() {
        addOnFailureListener { error.value = it.localizedMessage ?: "Не удалось сохранить" }
    }

    companion object {
        /** Lowercase, without diacritics, so "cevapi" finds "Ćevapi" and "ё" matches "е". */
        fun normalize(text: String): String =
            Normalizer.normalize(text.lowercase().replace("đ", "dj"), Normalizer.Form.NFD)
                .replace("\\p{Mn}+".toRegex(), "")
    }
}
