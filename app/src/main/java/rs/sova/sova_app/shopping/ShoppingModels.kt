package rs.sova.sova_app.shopping

import java.util.Date
import java.util.Locale

/**
 * One product in the shared catalog ("default products").
 * [needed] = on the list for the next trip, [bought] = checked off during the current trip.
 * [oneOff] products are deleted when the trip is finished instead of staying in the catalog.
 * [lastPrice] = price paid last time, in dinars (prefills the next trip).
 */
data class Product(
    val id: String = "",
    val name: String = "",
    val category: String = Categories.OTHER,
    val quantity: String = "",
    val needed: Boolean = false,
    val bought: Boolean = false,
    val oneOff: Boolean = false,
    val lastPrice: Long? = null,
)

/** A finished shopping trip with what was bought and what it cost. */
data class TripItem(val productId: String, val name: String, val category: String, val price: Long?)

data class Trip(val id: String, val date: Date, val items: List<TripItem>, val total: Long, val by: String)

/** Something to buy, e.g. from a recipe: ticks an existing product or adds a new one. */
data class ShoppingNeed(val name: String, val category: String, val note: String)

fun formatDinars(amount: Long): String = String.format(Locale.forLanguageTag("ru"), "%,d дин.", amount)

object Categories {
    const val OTHER = "Другое"
    val all = listOf(
        "Овощи и фрукты", "Хлеб и выпечка", "Молочное и яйца", "Мясо и рыба", "Бакалея", "Заморозка",
        "Напитки", "Сладости и снеки", "Хозтовары", "Гигиена", OTHER,
    )

    /** Category names used before the app was translated. */
    val legacy = mapOf(
        "Fruit & veg" to "Овощи и фрукты", "Bakery" to "Хлеб и выпечка", "Dairy & eggs" to "Молочное и яйца",
        "Meat & fish" to "Мясо и рыба", "Pantry" to "Бакалея", "Frozen" to "Заморозка", "Drinks" to "Напитки",
        "Snacks & sweets" to "Сладости и снеки", "Household" to "Хозтовары", "Personal care" to "Гигиена",
        "Other" to OTHER,
    )

    /** Sort order roughly following a walk through a typical store. */
    fun order(category: String): Int = all.indexOf(category).let { if (it < 0) all.size else it }
}

private val starter = listOf(
    Triple("Овощи и фрукты", "Tomatoes", "Помидоры"), Triple("Овощи и фрукты", "Cucumbers", "Огурцы"),
    Triple("Овощи и фрукты", "Peppers", "Перец"), Triple("Овощи и фрукты", "Potatoes", "Картофель"),
    Triple("Овощи и фрукты", "Onions", "Лук"), Triple("Овощи и фрукты", "Garlic", "Чеснок"),
    Triple("Овощи и фрукты", "Bananas", "Бананы"), Triple("Овощи и фрукты", "Apples", "Яблоки"),
    Triple("Овощи и фрукты", "Lemons", "Лимоны"),
    Triple("Хлеб и выпечка", "Bread", "Хлеб"),
    Triple("Молочное и яйца", "Milk", "Молоко"), Triple("Молочное и яйца", "Yogurt", "Йогурт"),
    Triple("Молочное и яйца", "Kajmak", "Каймак"), Triple("Молочное и яйца", "Cheese", "Сыр"),
    Triple("Молочное и яйца", "Butter", "Сливочное масло"), Triple("Молочное и яйца", "Eggs", "Яйца"),
    Triple("Мясо и рыба", "Chicken breast", "Куриная грудка"), Triple("Мясо и рыба", "Minced meat", "Фарш"),
    Triple("Мясо и рыба", "Ham", "Ветчина"),
    Triple("Бакалея", "Pasta", "Макароны"), Triple("Бакалея", "Rice", "Рис"), Triple("Бакалея", "Flour", "Мука"),
    Triple("Бакалея", "Sugar", "Сахар"), Triple("Бакалея", "Salt", "Соль"),
    Triple("Бакалея", "Sunflower oil", "Подсолнечное масло"), Triple("Бакалея", "Olive oil", "Оливковое масло"),
    Triple("Бакалея", "Coffee", "Кофе"), Triple("Бакалея", "Tea", "Чай"), Triple("Бакалея", "Ajvar", "Айвар"),
    Triple("Напитки", "Water", "Вода"), Triple("Напитки", "Juice", "Сок"),
    Triple("Сладости и снеки", "Chocolate", "Шоколад"),
    Triple("Хозтовары", "Toilet paper", "Туалетная бумага"), Triple("Хозтовары", "Paper towels", "Бумажные полотенца"),
    Triple("Хозтовары", "Dish soap", "Средство для посуды"), Triple("Хозтовары", "Laundry detergent", "Стиральный порошок"),
    Triple("Хозтовары", "Trash bags", "Мешки для мусора"),
    Triple("Гигиена", "Toothpaste", "Зубная паста"), Triple("Гигиена", "Shampoo", "Шампунь"),
    Triple("Гигиена", "Shower gel", "Гель для душа"),
)

/** Starter catalog, offered when the catalog is empty. Everything can be edited or deleted. */
val defaultProducts: List<Product> = starter.map { (category, _, name) -> Product(name = name, category = category) }

/** English starter names from before the translation → Russian (renamed automatically once). */
val legacyProductNames: Map<String, String> = starter.associate { (_, en, ru) -> en to ru }
