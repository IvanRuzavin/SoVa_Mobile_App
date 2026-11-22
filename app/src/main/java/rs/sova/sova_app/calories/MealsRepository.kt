package rs.sova.sova_app.calories

import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date

enum class MealType(val label: String, val emoji: String) {
    Breakfast("Завтрак", "🍳"),
    Lunch("Обед", "🍲"),
    Dinner("Ужин", "🍽️"),
    Snack("Перекусы", "🍎");

    companion object {
        fun fromName(name: String?) = entries.firstOrNull { it.name == name }

        fun forTime(time: LocalTime): MealType = when (time.hour) {
            in 5..10 -> Breakfast
            in 11..15 -> Lunch
            in 18..22 -> Dinner
            else -> Snack
        }
    }
}

/** One food eaten: [grams] of a food, with the food's per-100 g values copied in. */
data class FoodEntry(
    val id: String = "",
    val foodId: String = "",
    val foodName: String,
    val grams: Double,
    val kcalPer100: Double,
    val proteinPer100: Double,
    val carbsPer100: Double,
    val fatPer100: Double,
    val mealType: MealType,
    val eatenAt: Date,
) {
    val calories: Double get() = kcalPer100 * grams / 100
    val protein: Double get() = proteinPer100 * grams / 100
    val carbs: Double get() = carbsPer100 * grams / 100
    val fat: Double get() = fatPer100 * grams / 100
    val date: LocalDate get() = eatenAt.toInstant().atZone(ZoneId.systemDefault()).toLocalDate()

    companion object {
        fun of(food: Food, grams: Double, mealType: MealType, eatenAt: Date) = FoodEntry(
            foodId = food.id, foodName = food.name, grams = grams,
            kcalPer100 = food.kcal, proteinPer100 = food.protein, carbsPer100 = food.carbs, fatPer100 = food.fat,
            mealType = mealType, eatenAt = eatenAt,
        )
    }
}

data class NutritionGoals(val target: Int, val proteinGoal: Int, val daysBackfilled: Boolean)

/**
 * Firestore layout:
 *   meals/{uid}                     { dailyTarget, proteinGoal, daysBackfilled }
 *   meals/{uid}/entries/{id}        FoodEntry fields + rounded totals
 *   meals/{uid}/days/{yyyy-MM-dd}   NutritionDay summary (for history, gamification and the partner view)
 *   meals/_shared/foods/{id}        custom foods, shared by both of us
 * Writes are not awaited (offline-friendly), same as the shopping list.
 */
class MealsRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {

    private fun profile(uid: String) = db.collection("meals").document(uid)
    private fun entries(uid: String) = profile(uid).collection("entries")
    private fun days(uid: String) = profile(uid).collection("days")
    private val sharedDoc = db.collection("meals").document(SHARED_DOC)
    private val customFoods = sharedDoc.collection("foods")

    /**
     * Menu swaps («Другой вариант»), shared by both of us so the planned menu stays the same on both phones
     * and after restarts: meals/_shared { swaps: { "2026-11-22_Lunch": 1, … } }.
     */
    fun observeSwaps(): Flow<Map<Pair<LocalDate, MealType>, Int>> = callbackFlow {
        val registration = sharedDoc.addSnapshotListener { snapshot, _ ->
            val raw = snapshot?.get("swaps") as? Map<*, *> ?: emptyMap<Any, Any>()
            trySend(
                raw.entries.mapNotNull { (key, value) ->
                    val parts = (key as? String)?.split("_") ?: return@mapNotNull null
                    val date = runCatching { LocalDate.parse(parts[0]) }.getOrNull() ?: return@mapNotNull null
                    val type = MealType.fromName(parts.getOrNull(1)) ?: return@mapNotNull null
                    (date to type) to ((value as? Number)?.toInt() ?: 0)
                }.toMap()
            )
        }
        awaitClose { registration.remove() }
    }

    fun setSwap(date: LocalDate, type: MealType, value: Int): Task<Void> =
        sharedDoc.set(mapOf("swaps" to mapOf("${date}_${type.name}" to value)), SetOptions.merge())

    fun observeDay(uid: String, date: LocalDate): Flow<List<FoodEntry>> = callbackFlow {
        val zone = ZoneId.systemDefault()
        val start = Timestamp(Date.from(date.atStartOfDay(zone).toInstant()))
        val end = Timestamp(Date.from(date.plusDays(1).atStartOfDay(zone).toInstant()))
        val registration = entries(uid)
            .whereGreaterThanOrEqualTo("eatenAt", start)
            .whereLessThan("eatenAt", end)
            .orderBy("eatenAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents.orEmpty().map { it.toEntry() })
            }
        awaitClose { registration.remove() }
    }

    /** The most recent entries (any day), used for the "Recent" foods list. */
    fun observeRecent(uid: String, limit: Long = 80): Flow<List<FoodEntry>> = callbackFlow {
        val registration = entries(uid)
            .orderBy("eatenAt", Query.Direction.DESCENDING)
            .limit(limit)
            .addSnapshotListener { snapshot, _ -> trySend(snapshot?.documents.orEmpty().map { it.toEntry() }) }
        awaitClose { registration.remove() }
    }

    fun observeDays(uid: String): Flow<List<NutritionDay>> = callbackFlow {
        val registration = days(uid).addSnapshotListener { snapshot, _ ->
            trySend(snapshot?.documents.orEmpty().mapNotNull { it.toNutritionDay() })
        }
        awaitClose { registration.remove() }
    }

    fun writeDay(uid: String, day: NutritionDay) {
        days(uid).document(day.date.toString()).set(
            mapOf(
                "eaten" to day.eaten, "protein" to day.protein, "carbs" to day.carbs, "fat" to day.fat,
                "burned" to day.burned, "target" to day.target, "proteinGoal" to day.proteinGoal,
                "entries" to day.entries, "foods" to day.foods, "vegFruitGrams" to day.vegFruitGrams,
                "breakfast" to day.breakfast,
            )
        )
    }

    /** One-time: build day summaries for entries logged before summaries existed. */
    suspend fun backfillDays(uid: String, goals: NutritionGoals) {
        val all = entries(uid).get().await().documents.map { it.toEntry() }
        all.groupBy { it.date }.forEach { (date, list) ->
            writeDay(uid, NutritionDay.from(date, list, burned = null, target = goals.target, proteinGoal = goals.proteinGoal))
        }
        profile(uid).set(mapOf("daysBackfilled" to true), SetOptions.merge())
    }

    fun observeGoals(uid: String): Flow<NutritionGoals> = callbackFlow {
        val registration = profile(uid).addSnapshotListener { snapshot, _ ->
            trySend(
                NutritionGoals(
                    target = snapshot?.getLong("dailyTarget")?.toInt() ?: DEFAULT_TARGET,
                    proteinGoal = snapshot?.getLong("proteinGoal")?.toInt() ?: DEFAULT_PROTEIN,
                    daysBackfilled = snapshot?.getBoolean("daysBackfilled") == true,
                )
            )
        }
        awaitClose { registration.remove() }
    }

    fun setGoals(uid: String, kcal: Int, protein: Int): Task<Void> =
        profile(uid).set(mapOf("dailyTarget" to kcal, "proteinGoal" to protein), SetOptions.merge())

    fun observeCustomFoods(): Flow<List<Food>> = callbackFlow {
        val registration = customFoods.addSnapshotListener { snapshot, _ ->
            trySend(
                snapshot?.documents.orEmpty().map { doc ->
                    Food(
                        id = "custom:${doc.id}",
                        name = doc.getString("name").orEmpty(),
                        category = FoodDatabase.CUSTOM,
                        kcal = doc.getDouble("kcal") ?: 0.0,
                        protein = doc.getDouble("protein") ?: 0.0,
                        carbs = doc.getDouble("carbs") ?: 0.0,
                        fat = doc.getDouble("fat") ?: 0.0,
                        pieceGrams = doc.getLong("pieceGrams")?.toInt() ?: 0,
                        pieceName = doc.getString("pieceName").orEmpty(),
                        custom = true,
                    )
                }.sortedBy { it.name.lowercase() }
            )
        }
        awaitClose { registration.remove() }
    }

    fun saveEntry(uid: String, entry: FoodEntry): Task<*> {
        val data = mapOf(
            "foodId" to entry.foodId,
            "foodName" to entry.foodName,
            "grams" to entry.grams,
            "kcalPer100" to entry.kcalPer100,
            "proteinPer100" to entry.proteinPer100,
            "carbsPer100" to entry.carbsPer100,
            "fatPer100" to entry.fatPer100,
            "mealType" to entry.mealType.name,
            "eatenAt" to Timestamp(entry.eatenAt),
            "calories" to Math.round(entry.calories),
            "protein" to Math.round(entry.protein),
            "carbs" to Math.round(entry.carbs),
            "fat" to Math.round(entry.fat),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        return if (entry.id.isEmpty()) entries(uid).add(data) else entries(uid).document(entry.id).set(data)
    }

    fun deleteEntry(uid: String, id: String): Task<Void> = entries(uid).document(id).delete()

    fun saveCustomFood(food: Food): Task<*> {
        val data = mapOf(
            "name" to food.name.trim(),
            "kcal" to food.kcal,
            "protein" to food.protein,
            "carbs" to food.carbs,
            "fat" to food.fat,
            "pieceGrams" to food.pieceGrams,
            "pieceName" to food.pieceName.trim(),
        )
        val docId = food.id.removePrefix("custom:")
        return if (docId.isEmpty()) customFoods.add(data) else customFoods.document(docId).set(data)
    }

    fun deleteCustomFood(food: Food): Task<Void> = customFoods.document(food.id.removePrefix("custom:")).delete()

    private fun DocumentSnapshot.toNutritionDay(): NutritionDay? {
        val date = runCatching { LocalDate.parse(id) }.getOrNull() ?: return null
        return NutritionDay(
            date = date,
            eaten = getLong("eaten")?.toInt() ?: 0,
            protein = getLong("protein")?.toInt() ?: 0,
            carbs = getLong("carbs")?.toInt() ?: 0,
            fat = getLong("fat")?.toInt() ?: 0,
            burned = getLong("burned")?.toInt(),
            target = getLong("target")?.toInt() ?: DEFAULT_TARGET,
            proteinGoal = getLong("proteinGoal")?.toInt() ?: DEFAULT_PROTEIN,
            entries = getLong("entries")?.toInt() ?: 0,
            foods = (get("foods") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            vegFruitGrams = getLong("vegFruitGrams")?.toInt() ?: 0,
            breakfast = getBoolean("breakfast") == true,
        )
    }

    private fun DocumentSnapshot.toEntry(): FoodEntry {
        val eatenAt = getTimestamp("eatenAt")?.toDate() ?: Date()
        val grams = getDouble("grams")
        return if (grams != null) {
            FoodEntry(
                id = id,
                foodId = getString("foodId").orEmpty(),
                foodName = getString("foodName").orEmpty(),
                grams = grams,
                kcalPer100 = getDouble("kcalPer100") ?: 0.0,
                proteinPer100 = getDouble("proteinPer100") ?: 0.0,
                carbsPer100 = getDouble("carbsPer100") ?: 0.0,
                fatPer100 = getDouble("fatPer100") ?: 0.0,
                mealType = MealType.fromName(getString("mealType")) ?: MealType.Snack,
                eatenAt = eatenAt,
            )
        } else {
            // Older entries only stored totals: treat them as 100 g.
            FoodEntry(
                id = id,
                foodName = getString("name") ?: "Блюдо",
                grams = 100.0,
                kcalPer100 = getLong("calories")?.toDouble() ?: 0.0,
                proteinPer100 = getLong("protein")?.toDouble() ?: 0.0,
                carbsPer100 = getLong("carbs")?.toDouble() ?: 0.0,
                fatPer100 = getLong("fat")?.toDouble() ?: 0.0,
                mealType = MealType.forTime(eatenAt.toInstant().atZone(ZoneId.systemDefault()).toLocalTime()),
                eatenAt = eatenAt,
            )
        }
    }

    companion object {
        const val DEFAULT_TARGET = 2000
        const val DEFAULT_PROTEIN = 90
        private const val SHARED_DOC = "_shared"
    }
}
