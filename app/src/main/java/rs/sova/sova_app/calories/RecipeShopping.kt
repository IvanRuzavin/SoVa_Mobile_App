package rs.sova.sova_app.calories

import rs.sova.sova_app.shopping.ShoppingNeed
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Turns recipe ingredients into shopping-list items (merged, with amounts to buy). */
object RecipeShopping {
    /** Food-database names → the names used in the shopping list (incl. the starter products). */
    private val aliases = mapOf(
        "Яйцо" to "Яйца", "Яйцо варёное" to "Яйца", "Помидор" to "Помидоры", "Огурец" to "Огурцы",
        "Яблоко" to "Яблоки", "Банан" to "Бананы", "Лимон" to "Лимоны", "Лук репчатый" to "Лук",
        "Перец сладкий" to "Перец", "Молоко 1" to "Молоко", "Рис белый" to "Рис", "Мандарин" to "Мандарины",
        "Персик" to "Персики", "Груша" to "Груши", "Апельсин" to "Апельсины", "Кабачок" to "Кабачки",
        "Баклажан" to "Баклажаны", "Нут варёный" to "Нут", "Чечевица варёная" to "Чечевица",
        "Картофель" to "Картофель", "Фарш говяжий постный 10%" to "Фарш говяжий",
    )

    /** "Хек (ослич), сырой" → "Хек"; "Гречка, варёная" → "Гречка"; "Яйцо" → "Яйца". */
    fun shoppingName(foodName: String): String {
        val base = foodName.substringBefore(",").replace(Regex("\\s*\\(.*?\\)"), "").trim()
        return aliases[base] ?: aliases[base.substringBefore(",")] ?: base
    }

    private fun isCooked(foodName: String) = foodName.contains("варён") || foodName.contains("готов")

    fun needsFor(recipes: List<Recipe>, servings: Int): List<ShoppingNeed> {
        val totals = LinkedHashMap<String, Double>()
        recipes.forEach { r -> r.ingredients.forEach { totals.merge(it.foodName, it.grams * servings, Double::plus) } }

        return totals.entries.mapNotNull { (foodName, grams) ->
            val food = FoodDatabase.findByName(foodName) ?: return@mapNotNull null
            val amount = when {
                // Recipes use cooked weight; you buy it dry (grains/legumes roughly triple when cooked).
                isCooked(foodName) -> "≈${roundUp(grams * 0.4)} г сухого"
                food.pieceGrams > 0 && food.pieceName in setOf("шт", "яйцо") -> "${ceil(grams / food.pieceGrams).toInt()} шт"
                foodName.startsWith("Молоко") || foodName.startsWith("Кефир") -> "${roundUp(grams)} мл"
                else -> "${roundUp(grams)} г"
            }
            Triple(shoppingName(foodName), FoodDatabase.shoppingCategory(food.category), amount)
        }
            .groupBy { it.first }
            .map { (name, items) -> ShoppingNeed(name, items.first().second, "для рецептов: " + items.joinToString(" + ") { it.third }) }
    }

    private fun roundUp(grams: Double): Int = (ceil(grams / 10.0) * 10).roundToInt()
}
