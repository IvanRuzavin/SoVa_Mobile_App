package rs.sova.sova_app.calories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecipeBookTest {

    @Test
    fun everyIngredientExistsInFoodDatabase() {
        val missing = RecipeBook.all.flatMap { it.ingredients }.map { it.foodName }.distinct()
            .filter { FoodDatabase.findByName(it) == null }
        assertTrue("Unknown foods: $missing", missing.isEmpty())
    }

    @Test
    fun poolsAreLargeEnoughForACycle() {
        MealType.entries.forEach { type ->
            assertTrue("$type has ${RecipeBook.pool(type).size}", RecipeBook.pool(type).size >= MealPlanner.CYCLE_DAYS)
            assertEquals("duplicate ids in $type", RecipeBook.pool(type).size, RecipeBook.pool(type).map { it.id }.toSet().size)
        }
    }

    @Test
    fun portionsAreReasonable() {
        val ranges = mapOf(
            MealType.Breakfast to 250.0..650.0,
            MealType.Lunch to 380.0..850.0,
            MealType.Dinner to 250.0..700.0,
            MealType.Snack to 80.0..400.0,
        )
        val outOfRange = RecipeBook.all.filter { it.kcal !in ranges.getValue(it.mealType) }
            .map { "${it.name}: ${it.kcal.toInt()} kcal" }
        assertTrue("Out of range:\n${outOfRange.joinToString("\n")}", outOfRange.isEmpty())
    }

    @Test
    fun noRepeatsWithinACycle() {
        val start = LocalDate.ofEpochDay(MealPlanner.CYCLE_DAYS * 230L) // first day of a cycle
        MealType.entries.forEach { type ->
            val ids = (0 until MealPlanner.CYCLE_DAYS).map { MealPlanner.recipeFor(start.plusDays(it.toLong()), type).id }
            assertEquals("$type repeats within a cycle", ids.size, ids.toSet().size)
        }
    }

    @Test
    fun nextCycleIsDifferent() {
        val start = LocalDate.ofEpochDay(MealPlanner.CYCLE_DAYS * 230L)
        val next = start.plusDays(MealPlanner.CYCLE_DAYS.toLong())
        val a = (0 until 30).map { MealPlanner.recipeFor(start.plusDays(it.toLong()), MealType.Lunch).id }
        val b = (0 until 30).map { MealPlanner.recipeFor(next.plusDays(it.toLong()), MealType.Lunch).id }
        assertNotEquals(a, b)
    }

    @Test
    fun shoppingNamesMatchTheList() {
        assertEquals("Яйца", RecipeShopping.shoppingName("Яйцо"))
        assertEquals("Хек", RecipeShopping.shoppingName("Хек (ослич), сырой"))
        assertEquals("Гречка", RecipeShopping.shoppingName("Гречка, варёная"))
        assertEquals("Перец", RecipeShopping.shoppingName("Перец сладкий (паприка)"))
        assertEquals("Молоко", RecipeShopping.shoppingName("Молоко 1,5%"))
    }
}
