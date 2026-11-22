package rs.sova.sova_app.calories

import java.time.LocalDate
import kotlin.random.Random

/** [grams] per serving of a food from [FoodDatabase] (looked up by its Russian name). */
data class Ingredient(val foodName: String, val grams: Double) {
    val food: Food? get() = FoodDatabase.findByName(foodName)
}

/** A recipe; all amounts and nutrition values are per serving. */
data class Recipe(
    val id: String,
    val name: String,
    val mealType: MealType,
    val minutes: Int,
    val ingredients: List<Ingredient>,
    val steps: List<String>,
) {
    private fun sum(value: (Food) -> Double) = ingredients.sumOf { i -> i.food?.let { value(it) * i.grams / 100 } ?: 0.0 }
    val kcal: Double get() = sum { it.kcal }
    val protein: Double get() = sum { it.protein }
    val carbs: Double get() = sum { it.carbs }
    val fat: Double get() = sum { it.fat }
    val mainFood: String get() = ingredients.first().foodName
}

private fun i(name: String, grams: Number) = Ingredient(name, grams.toDouble())

/** A building block of generated recipes: [label] is the word used in the recipe name. */
private class Part(val key: String, val label: String, val items: List<Ingredient>, val step: String, val minutes: Int = 10)

/**
 * All recipes. Most are generated from healthy components (protein × side × vegetables,
 * porridge × fruit × nuts …), plus hand-written soups, salads and breakfasts.
 * Every pool is much larger than a 91-day cycle, so nothing repeats within a cycle.
 */
object RecipeBook {
    private const val OIL_STEP = "Заправьте оливковым маслом (около 2 ч. л. на порцию)."

    // ---------- Lunch & dinner components ----------
    private val proteins = listOf(
        Part("chicken", "Курица на гриле", listOf(i("Куриная грудка, сырая", 150)),
            "Курицу натрите солью, перцем и паприкой, обжарьте на гриле или сковороде по 6 минут с каждой стороны.", 15),
        Part("turkey", "Запечённая индейка", listOf(i("Индейка, грудка, сырая", 150)),
            "Индейку посолите, поперчите, добавьте чеснок и запекайте 25 минут при 190 °C.", 30),
        Part("beef", "Тушёная говядина", listOf(i("Говядина для тушения, сырая", 130), i("Лук репчатый", 40)),
            "Говядину нарежьте кубиками, обжарьте с луком, залейте водой и тушите под крышкой 60 минут.", 70),
        Part("pork", "Свинина на гриле", listOf(i("Свиная вырезка, сырая", 140)),
            "Вырезку нарежьте медальонами, приправьте и обжарьте по 4 минуты с каждой стороны.", 15),
        Part("salmon", "Запечённый лосось", listOf(i("Лосось, сырой", 130), i("Лимон", 15)),
            "Лосось сбрызните лимонным соком, посолите и запекайте 15 минут при 200 °C.", 20),
        Part("hake", "Хек на пару", listOf(i("Хек (ослич), сырой", 180), i("Лимон", 15)),
            "Хек посолите, приготовьте на пару 12–15 минут, подавайте с лимоном.", 20),
        Part("cod", "Запечённая треска", listOf(i("Треска, сырая", 180), i("Помидор", 60)),
            "Треску выложите на дольки помидора, посолите и запекайте 20 минут при 190 °C.", 25),
        Part("trout", "Форель на гриле", listOf(i("Форель, сырая", 150), i("Лимон", 15)),
            "Форель приправьте солью и травами, обжарьте на гриле по 4 минуты с каждой стороны.", 15),
        Part("meatballs", "Тефтели из говядины", listOf(i("Фарш говяжий постный 10%", 130), i("Яйцо", 15), i("Лук репчатый", 30)),
            "Фарш смешайте с яйцом и мелко нарезанным луком, сформируйте тефтели и запекайте 25 минут при 190 °C.", 35),
        Part("chickpeas", "Нут по-средиземноморски", listOf(i("Нут варёный", 200), i("Томаты консервированные (пелат)", 100)),
            "Нут прогрейте с томатами, чесноком и паприкой 10 минут.", 15),
        Part("lentils", "Тушёная чечевица", listOf(i("Чечевица варёная", 200), i("Морковь", 40)),
            "Чечевицу потушите с тёртой морковью и специями 10 минут.", 15),
        Part("tofu", "Тофу в соевом соусе", listOf(i("Тофу", 150), i("Соевый соус", 10)),
            "Тофу нарежьте кубиками, обжарьте до корочки и полейте соевым соусом.", 15),
        Part("shrimp", "Креветки с чесноком", listOf(i("Креветки, сырые", 150), i("Чеснок", 4)),
            "Креветки обжарьте с чесноком 3–4 минуты до розового цвета.", 10),
    )

    private val sides = listOf(
        Part("buckwheat", "гречкой", listOf(i("Гречка, варёная", 180)), "Гречку отварите 15–18 минут.", 20),
        Part("brownrice", "бурым рисом", listOf(i("Рис бурый, варёный", 170)), "Бурый рис отварите 30 минут.", 35),
        Part("rice", "рисом", listOf(i("Рис белый, сухой", 65)), "Рис отварите 15 минут.", 20),
        Part("pasta", "цельнозерновыми макаронами", listOf(i("Макароны цельнозерновые, варёные", 180)), "Макароны отварите до состояния al dente.", 15),
        Part("bulgur", "булгуром", listOf(i("Булгур, готовый", 200)), "Булгур залейте кипятком и оставьте под крышкой на 15 минут.", 15),
        Part("quinoa", "киноа", listOf(i("Киноа, готовая", 180)), "Киноа промойте и отварите 15 минут.", 20),
        Part("potato", "запечённым картофелем", listOf(i("Картофель, сырой", 250)), "Картофель нарежьте дольками, приправьте и запекайте 35 минут при 200 °C.", 40),
        Part("sweetpotato", "бататом", listOf(i("Батат", 220)), "Батат нарежьте кубиками и запекайте 30 минут при 200 °C.", 35),
        Part("couscous", "кускусом", listOf(i("Кускус, готовый", 170)), "Кускус залейте кипятком 1:1 и оставьте на 5 минут.", 10),
    )

    private val vegs = listOf(
        Part("broccoli", "брокколи", listOf(i("Брокколи", 150)), "Брокколи приготовьте на пару 6–7 минут.", 10),
        Part("cauliflower", "цветной капустой", listOf(i("Цветная капуста", 150)), "Цветную капусту запеките или отварите 10 минут.", 15),
        Part("greenbeans", "стручковой фасолью", listOf(i("Стручковая фасоль", 150)), "Стручковую фасоль отварите 6 минут.", 10),
        Part("zucchini", "кабачком", listOf(i("Кабачок", 200)), "Кабачок нарежьте кружками и обжарьте на гриле.", 10),
        Part("peppers", "перцем и томатами", listOf(i("Перец сладкий (паприка)", 100), i("Помидор", 100)), "Перец и помидоры потушите 10 минут.", 15),
        Part("spinach", "шпинатом", listOf(i("Шпинат", 100), i("Чеснок", 3)), "Шпинат прогрейте с чесноком 2–3 минуты.", 5),
        Part("carrot", "морковью", listOf(i("Морковь", 130)), "Морковь нарежьте брусочками и запеките или потушите 15 минут.", 15),
        Part("cabbage", "тушёной капустой", listOf(i("Капуста белокочанная", 180)), "Капусту нашинкуйте и потушите 15 минут.", 20),
        Part("eggplant", "баклажаном", listOf(i("Баклажан", 170)), "Баклажан нарежьте и запеките 20 минут при 200 °C.", 25),
        Part("vegmix", "овощной смесью", listOf(i("Овощная смесь, замороженная", 200)), "Овощную смесь потушите 10 минут.", 10),
        Part("salad", "салатом из огурцов и помидоров", listOf(i("Огурец", 120), i("Помидор", 120)), "Огурцы и помидоры нарежьте салатом.", 5),
    )

    private val oil = i("Оливковое масло", 10)

    private fun buildLunches(): List<Recipe> {
        val generated = proteins.flatMap { p ->
            sides.flatMap { s ->
                vegs.map { v ->
                    Recipe(
                        id = "L:${p.key}:${s.key}:${v.key}",
                        name = "${p.label} с ${s.label} и ${v.label}",
                        mealType = MealType.Lunch,
                        minutes = maxOf(p.minutes, s.minutes, v.minutes) + 5,
                        ingredients = p.items + s.items + v.items + oil,
                        steps = listOf(s.step, p.step, v.step, OIL_STEP),
                    )
                }
            }
        }
        return generated + soups
    }

    private fun buildDinners(): List<Recipe> {
        // Skip pairs that are too similar to taste like two different sides.
        val tooSimilar = setOf(setOf("cauliflower", "cabbage"), setOf("broccoli", "cauliflower"), setOf("peppers", "salad"))
        val pairs = vegs.indices.flatMap { a -> (a + 1 until vegs.size).map { b -> vegs[a] to vegs[b] } }
            .filter { (v1, v2) -> setOf(v1.key, v2.key) !in tooSimilar }
        val generated = proteins.flatMap { p ->
            pairs.map { (v1, v2) ->
                Recipe(
                    id = "D:${p.key}:${v1.key}:${v2.key}",
                    name = "${p.label} с ${v1.label} и ${v2.label}",
                    mealType = MealType.Dinner,
                    minutes = maxOf(p.minutes, v1.minutes, v2.minutes) + 5,
                    ingredients = p.items + v1.items + v2.items + oil,
                    steps = listOf(p.step, v1.step, v2.step, OIL_STEP),
                )
            }
        }
        return generated + salads
    }

    // ---------- Hand-written ----------
    private fun recipe(id: String, name: String, type: MealType, minutes: Int, ingredients: List<Ingredient>, vararg steps: String) =
        Recipe(id, name, type, minutes, ingredients, steps.toList())

    private val soups = listOf(
        recipe("S:lentil", "Чечевичный суп с хлебом", MealType.Lunch, 40, listOf(
            i("Чечевица, сухая", 60), i("Морковь", 60), i("Лук репчатый", 40), i("Томаты консервированные (пелат)", 100),
            i("Чеснок", 4), i("Оливковое масло", 8), i("Цельнозерновой хлеб", 50),
        ), "Лук, морковь и чеснок обжарьте на масле 5 минут.", "Добавьте промытую чечевицу, томаты и 500 мл воды на порцию.",
            "Варите 25 минут, посолите и при желании пюрируйте блендером.", "Подавайте с ломтиком хлеба."),
        recipe("S:chicken", "Куриный суп с овощами", MealType.Lunch, 45, listOf(
            i("Куриная грудка, сырая", 110), i("Картофель, сырой", 150), i("Морковь", 60), i("Лук репчатый", 40),
            i("Макароны, сухие", 25), i("Петрушка", 5), i("Цельнозерновой хлеб", 40),
        ), "Курицу залейте 600 мл воды на порцию и варите 20 минут, снимая пену.", "Добавьте картофель, морковь и лук, варите 15 минут.",
            "Добавьте макароны и варите ещё 7 минут.", "Посыпьте петрушкой, подавайте с хлебом."),
        recipe("S:bean", "Лёгкий фасолевый суп (пасуль)", MealType.Lunch, 90, listOf(
            i("Фасоль (пасуль), сухая", 70), i("Морковь", 50), i("Лук репчатый", 40), i("Перец сладкий (паприка)", 50),
            i("Томатная паста", 15), i("Оливковое масло", 8), i("Цельнозерновой хлеб", 40),
        ), "Фасоль замочите на ночь, затем отварите 60 минут.", "Обжарьте лук, морковь и перец, добавьте томатную пасту.",
            "Соедините с фасолью, варите 15 минут, приправьте паприкой и лавровым листом."),
        recipe("S:pumpkin", "Тыквенный крем-суп с семечками", MealType.Lunch, 35, listOf(
            i("Тыква", 300), i("Морковь", 60), i("Лук репчатый", 40), i("Сливки для готовки 20%", 30),
            i("Тыквенные семечки", 15), i("Цельнозерновой хлеб", 50),
        ), "Тыкву, морковь и лук нарежьте и варите в 300 мл воды 20 минут.", "Пюрируйте блендером, добавьте сливки, посолите.",
            "Посыпьте тыквенными семечками, подавайте с хлебом."),
        recipe("S:broccoli", "Крем-суп из брокколи", MealType.Lunch, 30, listOf(
            i("Брокколи", 250), i("Картофель, сырой", 120), i("Лук репчатый", 40), i("Сливки для готовки 20%", 30),
            i("Гауда", 20), i("Цельнозерновой хлеб", 50),
        ), "Брокколи, картофель и лук варите 15 минут в 300 мл воды.", "Пюрируйте, добавьте сливки и тёртый сыр.", "Подавайте с хлебом."),
        recipe("S:fish", "Рыбная чорба", MealType.Lunch, 40, listOf(
            i("Хек (ослич), сырой", 160), i("Картофель, сырой", 130), i("Морковь", 50), i("Лук репчатый", 40),
            i("Помидор", 80), i("Рис белый, сухой", 15), i("Цельнозерновой хлеб", 40),
        ), "Овощи и рис залейте 500 мл воды на порцию, варите 15 минут.", "Добавьте кусочки рыбы и варите ещё 10 минут.",
            "Посолите, добавьте паприку и зелень."),
        recipe("S:veggie", "Овощной суп с фрикадельками", MealType.Lunch, 40, listOf(
            i("Фарш говяжий постный 10%", 100), i("Картофель, сырой", 130), i("Морковь", 50), i("Перец сладкий (паприка)", 50),
            i("Стручковая фасоль", 60), i("Цельнозерновой хлеб", 40),
        ), "Из фарша сформируйте маленькие фрикадельки.", "Овощи варите 15 минут в 500 мл воды, затем добавьте фрикадельки на 10 минут.",
            "Посолите и подавайте с хлебом."),
    )

    private val salads = listOf(
        recipe("SL:tuna", "Салат с тунцом и яйцом", MealType.Dinner, 15, listOf(
            i("Тунец в собственном соку", 120), i("Салат листовой", 80), i("Помидор", 100), i("Огурец", 100),
            i("Яйцо варёное", 50), i("Кукуруза сладкая", 40), i("Оливковое масло", 10),
        ), "Яйцо сварите вкрутую (10 минут).", "Нарежьте овощи, добавьте тунец, кукурузу и яйцо.", OIL_STEP),
        recipe("SL:greek", "Греческий салат с курицей", MealType.Dinner, 20, listOf(
            i("Куриная грудка, сырая", 120), i("Помидор", 120), i("Огурец", 120), i("Перец сладкий (паприка)", 60),
            i("Фета (овечий сыр)", 40), i("Оливки", 20), i("Оливковое масло", 10),
        ), "Курицу обжарьте и нарежьте полосками.", "Нарежьте овощи крупно, добавьте фету и оливки.", OIL_STEP),
        recipe("SL:shopska", "Шопский салат с яйцом и хлебом", MealType.Dinner, 15, listOf(
            i("Помидор", 150), i("Огурец", 120), i("Перец сладкий (паприка)", 80), i("Белый сыр (бели сир)", 50),
            i("Яйцо варёное", 50), i("Подсолнечное масло", 10), i("Ржаной хлеб", 40),
        ), "Нарежьте овощи кубиками, посолите.", "Сверху натрите белый сыр, добавьте яйцо.", "Заправьте маслом, подавайте с хлебом."),
        recipe("SL:quinoa", "Салат с нутом и киноа", MealType.Dinner, 20, listOf(
            i("Нут варёный", 120), i("Киноа, готовая", 120), i("Огурец", 100), i("Помидоры черри", 100),
            i("Петрушка", 10), i("Лимон", 20), i("Оливковое масло", 10),
        ), "Киноа отварите и остудите.", "Смешайте с нутом, нарезанными овощами и петрушкой.", "Заправьте лимонным соком и маслом."),
        recipe("SL:salmon", "Тёплый салат с лососем и авокадо", MealType.Dinner, 20, listOf(
            i("Лосось, сырой", 110), i("Авокадо", 70), i("Руккола", 50), i("Помидоры черри", 100), i("Лимон", 15),
        ), "Лосось запеките 12 минут при 200 °C и разберите на кусочки.", "Выложите на рукколу с черри и авокадо, сбрызните лимоном."),
    )

    // ---------- Breakfasts ----------
    private class Bowl(val key: String, val template: String, val items: List<Ingredient>, val step: String, val minutes: Int)

    private val porridges = listOf(
        Bowl("oat", "Овсянка на молоке с %s и %s", listOf(i("Овсяные хлопья", 60), i("Молоко 1,5%", 200)),
            "Залейте хлопья молоком и варите 5–7 минут, помешивая.", 10),
        Bowl("semolina", "Манная каша с %s и %s", listOf(i("Манка, сухая", 50), i("Молоко 1,5%", 220)),
            "Всыпьте манку в кипящее молоко тонкой струйкой и варите 3 минуты, помешивая.", 10),
        Bowl("oatyog", "Овсянка с йогуртом, %s и %s", listOf(i("Овсяные хлопья", 50), i("Греческий йогурт 2%", 100)),
            "Сварите хлопья на воде 5 минут, остудите немного и смешайте с йогуртом.", 10),
        Bowl("overnight", "Ленивая овсянка на кефире с %s и %s", listOf(i("Овсяные хлопья", 50), i("Кефир", 200), i("Семена чиа", 10)),
            "Вечером смешайте хлопья, кефир и чиа в банке и уберите в холодильник на ночь.", 5),
    )
    private val fruits = listOf(
        Part("banana", "бананом", listOf(i("Банан", 100)), ""), Part("apple", "яблоком и корицей", listOf(i("Яблоко", 120)), ""),
        Part("strawberry", "клубникой", listOf(i("Клубника", 100)), ""), Part("raspberry", "малиной", listOf(i("Малина", 80)), ""),
        Part("blueberry", "черникой", listOf(i("Черника", 80)), ""), Part("pear", "грушей", listOf(i("Груша", 120)), ""),
        Part("peach", "персиком", listOf(i("Персик", 120)), ""), Part("apricot", "курагой", listOf(i("Курага", 25)), ""),
        Part("raisin", "изюмом", listOf(i("Изюм", 20)), ""), Part("dates", "финиками", listOf(i("Финики", 24)), ""),
    )
    private val toppings = listOf(
        Part("walnut", "грецкими орехами", listOf(i("Грецкие орехи", 15)), ""), Part("almond", "миндалём", listOf(i("Миндаль", 15)), ""),
        Part("honey", "мёдом", listOf(i("Мёд", 12)), ""), Part("pb", "арахисовой пастой", listOf(i("Арахисовая паста", 15)), ""),
        Part("flax", "льняным семенем", listOf(i("Семена льна", 10)), ""), Part("hazelnut", "фундуком", listOf(i("Фундук (лешник)", 15)), ""),
    )
    private val yogurtBases = listOf(
        Bowl("greek", "Греческий йогурт с %s и %s", listOf(i("Греческий йогурт 2%", 200)), "", 5),
        Bowl("skyr", "Скир с %s и %s", listOf(i("Скир", 200)), "", 5),
        Bowl("cottage", "Творог с %s и %s", listOf(i("Творог обезжиренный (посни сир)", 180)), "", 5),
    )
    private val cereals = listOf(
        Part("granola", "гранолой", listOf(i("Гранола", 40)), ""), Part("muesli", "мюсли", listOf(i("Мюсли", 40)), ""),
    )
    private val eggVegs = listOf(
        Part("tomato", "помидорами", listOf(i("Помидор", 100)), ""), Part("spinach", "шпинатом", listOf(i("Шпинат", 60)), ""),
        Part("pepper", "перцем", listOf(i("Перец сладкий (паприка)", 80)), ""), Part("mushroom", "шампиньонами", listOf(i("Шампиньоны", 80)), ""),
        Part("zucchini", "кабачком", listOf(i("Кабачок", 100)), ""), Part("onion", "зелёным луком", listOf(i("Зелёный лук", 20)), ""),
        Part("broccoli", "брокколи", listOf(i("Брокколи", 80)), ""),
    )
    private val eggCheeses = listOf(
        Part("feta", "фетой", listOf(i("Фета (овечий сыр)", 30)), ""), Part("white", "белым сыром", listOf(i("Белый сыр (бели сир)", 30)), ""),
        Part("mozzarella", "моцареллой", listOf(i("Моцарелла", 30)), ""), Part("gouda", "гаудой", listOf(i("Гауда", 20)), ""),
    )

    private fun buildBreakfasts(): List<Recipe> {
        val porridgeRecipes = porridges.flatMap { b ->
            fruits.flatMap { f ->
                toppings.map { t ->
                    Recipe(
                        "B:${b.key}:${f.key}:${t.key}", b.template.format(f.label, t.label), MealType.Breakfast, b.minutes,
                        b.items + f.items + t.items,
                        listOf(b.step, "Сверху выложите нарезанные фрукты и добавьте топпинг (орехи, мёд или пасту)."),
                    )
                }
            }
        }
        val yogurtRecipes = yogurtBases.flatMap { b ->
            cereals.flatMap { c ->
                fruits.map { f ->
                    Recipe(
                        "B:${b.key}:${c.key}:${f.key}", b.template.format(c.label, f.label), MealType.Breakfast, 5,
                        b.items + c.items + f.items,
                        listOf("Выложите основу в миску.", "Добавьте ${c.label.let { if (it == "мюсли") "мюсли" else "гранолу" }} и нарезанные фрукты."),
                    )
                }
            }
        }
        val breads = listOf(i("Цельнозерновой хлеб", 40), i("Ржаной хлеб", 40))
        val eggRecipes = listOf("Омлет" to "Взбейте яйца со щепоткой соли, вылейте на разогретую сковороду с маслом и готовьте под крышкой 5 минут.",
            "Скрэмбл" to "Яйца вылейте на сковороду с маслом и аккуратно помешивайте 2–3 минуты до мягких хлопьев.")
            .flatMapIndexed { styleIndex, (style, eggStep) ->
                eggVegs.flatMap { v ->
                    eggCheeses.mapIndexed { ci, c ->
                        Recipe(
                            "B:${style}:${v.key}:${c.key}", "$style с ${v.label} и ${c.label}, тост", MealType.Breakfast, 15,
                            listOf(i("Яйцо", 110), i("Сливочное масло", 5)) + v.items + c.items + breads[(ci + styleIndex) % 2],
                            listOf("Овощи нарежьте и обжарьте 3 минуты.", eggStep, "Посыпьте сыром, подавайте с тостом."),
                        )
                    }
                }
            }
        return porridgeRecipes + yogurtRecipes + eggRecipes + specialBreakfasts
    }

    private val specialBreakfasts = listOf(
        recipe("B:avocado", "Тост с авокадо и яйцом", MealType.Breakfast, 15, listOf(
            i("Цельнозерновой хлеб", 60), i("Авокадо", 60), i("Яйцо варёное", 50), i("Помидоры черри", 50),
        ), "Яйцо сварите 7 минут.", "Авокадо разомните вилкой с солью и лимоном, намажьте на тост.", "Сверху выложите яйцо и черри."),
        recipe("B:cottagetoast", "Тост с творогом и помидорами", MealType.Breakfast, 10, listOf(
            i("Ржаной хлеб", 60), i("Творог (млади сир)", 100), i("Помидор", 100), i("Зелёный лук", 10),
        ), "Творог смешайте с зелёным луком и щепоткой соли.", "Намажьте на хлеб, сверху — кружочки помидора."),
        recipe("B:salmontoast", "Тост с копчёным лососем", MealType.Breakfast, 10, listOf(
            i("Цельнозерновой хлеб", 60), i("Сливочный сыр (крем сир)", 30), i("Лосось копчёный", 50), i("Огурец", 60),
        ), "Намажьте хлеб сливочным сыром.", "Выложите лосось и тонкие ломтики огурца."),
        recipe("B:hummustoast", "Тост с хумусом и овощами", MealType.Breakfast, 10, listOf(
            i("Цельнозерновой хлеб", 60), i("Хумус", 50), i("Огурец", 80), i("Помидоры черри", 60), i("Яйцо варёное", 50),
        ), "Намажьте хлеб хумусом.", "Сверху — огурец, черри и половинки яйца."),
        recipe("B:pbtoast", "Тост с арахисовой пастой и бананом", MealType.Breakfast, 5, listOf(
            i("Цельнозерновой хлеб", 60), i("Арахисовая паста", 20), i("Банан", 100), i("Молоко 1,5%", 200),
        ), "Намажьте хлеб арахисовой пастой.", "Сверху выложите кружочки банана, запивайте стаканом молока."),
        recipe("B:syrniki", "Запечённые сырники с клубникой", MealType.Breakfast, 30, listOf(
            i("Творог (млади сир)", 150), i("Яйцо", 30), i("Мука цельнозерновая", 30), i("Сметана (павлака) 20%", 20), i("Клубника", 80),
        ), "Смешайте творог, яйцо и муку.", "Сформируйте сырники и запекайте 20 минут при 180 °C.", "Подавайте со сметаной и клубникой."),
    )

    // ---------- Snacks ----------
    private val snackFruits = listOf(
        "Яблоко" to i("Яблоко", 150), "Банан" to i("Банан", 110), "Груша" to i("Груша", 150), "Апельсин" to i("Апельсин", 180),
        "Киви" to i("Киви", 150), "Мандарины" to i("Мандарин", 160), "Персик" to i("Персик", 150), "Клубника" to i("Клубника", 200),
        "Виноград" to i("Виноград", 120), "Черника" to i("Черника", 120),
    )
    private val snackAdds = listOf(
        "грецкие орехи" to i("Грецкие орехи", 15), "миндаль" to i("Миндаль", 20), "кешью" to i("Кешью", 20),
        "фисташки" to i("Фисташки", 20), "греческий йогурт" to i("Греческий йогурт 2%", 120), "скир" to i("Скир", 120),
        "творог" to i("Творог обезжиренный (посни сир)", 100), "кефир" to i("Кефир", 200),
        "тёмный шоколад" to i("Тёмный шоколад 70%", 10), "арахисовая паста" to i("Арахисовая паста", 12),
    )

    private fun buildSnacks(): List<Recipe> {
        val generated = snackFruits.flatMap { (fruitName, fruit) ->
            snackAdds.map { (addName, add) ->
                Recipe(
                    "SN:${fruit.foodName}:${add.foodName}", "$fruitName и $addName", MealType.Snack, 5, listOf(fruit, add),
                    listOf("Вымойте и нарежьте фрукт.", "Подавайте вместе: $addName — отдельно или сверху."),
                )
            }
        }
        val veggie = listOf(
            recipe("SN:hummus-carrot", "Хумус с морковными палочками", MealType.Snack, 5, listOf(i("Хумус", 50), i("Морковь", 120)),
                "Морковь нарежьте палочками и макайте в хумус."),
            recipe("SN:hummus-cucumber", "Хумус с огурцом и перцем", MealType.Snack, 5, listOf(i("Хумус", 50), i("Огурец", 100), i("Перец сладкий (паприка)", 80)),
                "Овощи нарежьте палочками и подавайте с хумусом."),
            recipe("SN:ricecake-cottage", "Рисовые хлебцы с творогом", MealType.Snack, 5, listOf(i("Рисовые хлебцы", 18), i("Творог (млади сир)", 80), i("Огурец", 50)),
                "Намажьте хлебцы творогом, сверху — ломтики огурца."),
            recipe("SN:ricecake-pb", "Рисовые хлебцы с арахисовой пастой", MealType.Snack, 5, listOf(i("Рисовые хлебцы", 18), i("Арахисовая паста", 15), i("Банан", 60)),
                "Намажьте хлебцы пастой, сверху — кружочки банана."),
            recipe("SN:smoothie-berry", "Ягодный смузи", MealType.Snack, 5, listOf(i("Клубника", 100), i("Банан", 60), i("Кефир", 200)),
                "Взбейте всё блендером до однородности."),
            recipe("SN:smoothie-green", "Зелёный смузи", MealType.Snack, 5, listOf(i("Шпинат", 40), i("Банан", 100), i("Яблоко", 80), i("Кефир", 150)),
                "Взбейте всё блендером до однородности."),
        )
        return generated + veggie
    }

    val breakfasts: List<Recipe> by lazy { buildBreakfasts() }
    val lunches: List<Recipe> by lazy { buildLunches() }
    val dinners: List<Recipe> by lazy { buildDinners() }
    val snacks: List<Recipe> by lazy { buildSnacks() }

    fun pool(type: MealType): List<Recipe> = when (type) {
        MealType.Breakfast -> breakfasts
        MealType.Lunch -> lunches
        MealType.Dinner -> dinners
        MealType.Snack -> snacks
    }

    val all: List<Recipe> get() = breakfasts + lunches + dinners + snacks
}

/**
 * Daily menu: a 91-day (≈3-month) cycle per meal type. Each cycle uses its own shuffle of the
 * (much larger) recipe pools, so a recipe never repeats within a cycle and the next cycle differs.
 */
object MealPlanner {
    const val CYCLE_DAYS = 91

    fun cycleOf(date: LocalDate): Int = Math.floorDiv(date.toEpochDay(), CYCLE_DAYS.toLong()).toInt()
    fun dayInCycle(date: LocalDate): Int = Math.floorMod(date.toEpochDay(), CYCLE_DAYS.toLong()).toInt()

    private val orders = HashMap<Pair<Int, MealType>, List<Recipe>>()

    private fun order(cycle: Int, type: MealType): List<Recipe> = synchronized(orders) {
        orders.getOrPut(cycle to type) {
            RecipeBook.pool(type).shuffled(Random(cycle * 7919 + type.ordinal * 104_729 + 17))
        }
    }

    /** [swap] > 0 shows an alternative ("другой вариант"). */
    fun recipeFor(date: LocalDate, type: MealType, swap: Int = 0): Recipe {
        val list = order(cycleOf(date), type)
        val day = dayInCycle(date)
        val lunchMain = if (type == MealType.Dinner) recipeFor(date, MealType.Lunch).mainFood else null
        var k = swap
        while (true) {
            val recipe = list[(day + CYCLE_DAYS * k) % list.size]
            // Don't serve the same main ingredient for lunch and dinner on one day.
            if (lunchMain != null && recipe.mainFood == lunchMain && k < swap + 5) {
                k++
                continue
            }
            return recipe
        }
    }

    fun dayMenu(date: LocalDate, swaps: Map<MealType, Int> = emptyMap()): Map<MealType, Recipe> =
        MealType.entries.associateWith { recipeFor(date, it, swaps[it] ?: 0) }
}
