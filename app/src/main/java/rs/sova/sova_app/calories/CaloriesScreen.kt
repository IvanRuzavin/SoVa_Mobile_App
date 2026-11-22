package rs.sova.sova_app.calories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import rs.sova.sova_app.activity.Gamification
import rs.sova.sova_app.profile.Avatar
import rs.sova.sova_app.profile.LocalProfiles
import rs.sova.sova_app.profile.PersonSwitcher
import rs.sova.sova_app.ui.AchievementsCard
import rs.sova.sova_app.ui.AchievementsDialog
import rs.sova.sova_app.ui.HistoryMetric
import rs.sova.sova_app.ui.HistoryScreen
import rs.sova.sova_app.ui.RU
import rs.sova.sova_app.ui.SectionCard
import rs.sova.sova_app.ui.StatBox
import rs.sova.sova_app.ui.WeekPreviewCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

@Composable
fun CaloriesScreen(modifier: Modifier = Modifier, viewModel: CaloriesViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var addingTo by rememberSaveable { mutableStateOf<MealType?>(null) }
    var editing by remember { mutableStateOf<FoodEntry?>(null) }
    var editGoals by remember { mutableStateOf(false) }
    var showAchievements by remember { mutableStateOf(false) }
    var historyFor by remember { mutableStateOf<String?>(null) }
    val menu by viewModel.menu.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var openRecipeType by remember { mutableStateOf<MealType?>(null) }
    var planning by remember { mutableStateOf(false) }
    val swaps by viewModel.recipeSwaps.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshBurned() }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            PersonSwitcher(state.viewedUid, viewModel::view, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        item { DayHeader(state, onPrevious = viewModel::previousDay, onNext = viewModel::nextDay) }
        item { SummaryCard(state, editable = state.isMe, onEditGoals = { editGoals = true }) }
        item {
            MenuCard(
                date = state.date,
                menu = menu,
                onOpen = {
                    viewModel.dismissNotice()
                    openRecipeType = it.mealType
                },
                onAllToShopping = { viewModel.addToShopping(menu.values.toList(), servings = 2) },
                onPlan = {
                    viewModel.dismissNotice()
                    planning = true
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (openRecipeType == null && !planning && notice != null) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(notice!!, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::dismissNotice) { Text("OK") }
                }
            }
        }
        state.error?.let { error ->
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::dismissError) { Text("OK") }
                }
            }
        }
        MealType.entries.forEach { type ->
            val entries = state.entriesFor(type)
            item(key = "header-$type") {
                MealHeader(
                    type,
                    kcal = entries.sumOf { it.calories }.roundToInt(),
                    onAdd = if (state.isMe) ({ addingTo = type }) else null,
                )
            }
            items(entries, key = { it.id }) { entry ->
                EntryRow(entry, onClick = if (state.isMe) ({ editing = entry }) else null)
            }
            item(key = "divider-$type") { HorizontalDivider(Modifier.padding(horizontal = 12.dp)) }
        }
        item {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val days = state.daysOf(state.viewedUid)
                WeekPreviewCard("Калории за неделю", nutritionMetrics(days).first()) { historyFor = state.viewedUid }
                val progress = state.progress
                if (progress != null) {
                    LevelCard(progress)
                    CoupleCard(state)
                    AchievementsCard(progress.achievements, onShowAll = { showAchievements = true })
                } else {
                    Text(
                        "Записывайте питание хотя бы 2 раза в день — появятся уровни, серии и достижения 🦉",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (planning) {
        PlanDialog(
            startDate = LocalDate.now(),
            swaps = swaps,
            notice = notice,
            onSwap = viewModel::swapRecipe,
            onAddToShopping = viewModel::addToShopping,
            onDismissNotice = viewModel::dismissNotice,
            onDismiss = { planning = false },
        )
    }
    openRecipeType?.let { type ->
        menu[type]?.let { recipe ->
            RecipeDialog(
                recipe = recipe,
                canLog = state.isMe,
                notice = notice,
                onAddToShopping = { servings -> viewModel.addToShopping(listOf(recipe), servings) },
                onLog = { viewModel.logRecipe(recipe) },
                onSwap = {
                    viewModel.dismissNotice()
                    viewModel.swapRecipe(type)
                },
                onDismiss = { openRecipeType = null },
            )
        }
    }
    addingTo?.let { type ->
        FoodPicker(
            mealType = type,
            recentFoods = state.recentFoods,
            customFoods = state.customFoods,
            onAdd = { food, grams -> viewModel.add(food, grams, type) },
            onSaveCustomFood = viewModel::saveCustomFood,
            onDeleteCustomFood = viewModel::deleteCustomFood,
            onDismiss = { addingTo = null },
        )
    }
    editing?.let { entry ->
        var mealType by remember(entry.id) { mutableStateOf(entry.mealType) }
        AmountDialog(
            food = Food(
                id = entry.foodId, name = entry.foodName, category = "",
                kcal = entry.kcalPer100, protein = entry.proteinPer100, carbs = entry.carbsPer100, fat = entry.fatPer100,
            ).let { base ->
                (FoodDatabase.find(entry.foodId) ?: state.customFoods.firstOrNull { it.id == entry.foodId })
                    ?.let { base.copy(pieceGrams = it.pieceGrams, pieceName = it.pieceName) } ?: base
            },
            initialGrams = entry.grams,
            mealType = mealType,
            onMealTypeChange = { mealType = it },
            onConfirm = { grams ->
                viewModel.update(entry.copy(grams = grams, mealType = mealType))
                editing = null
            },
            onDelete = {
                viewModel.delete(entry)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (editGoals) {
        GoalsDialog(state.goals.target, state.goals.proteinGoal, onDismiss = { editGoals = false }) { kcal, protein ->
            viewModel.setGoals(kcal, protein)
            editGoals = false
        }
    }
    if (showAchievements) {
        state.progress?.let { AchievementsDialog("Достижения питания", it.achievements, onDismiss = { showAchievements = false }) }
    }
    historyFor?.let { uid ->
        val days = state.daysOf(uid)
        HistoryScreen(
            title = "История: питание",
            selectedUid = uid,
            onSelectUid = { historyFor = it },
            metrics = nutritionMetrics(days),
            dayDetail = { date -> HistoryDay(uid, date, days[date], viewModel) },
            onDismiss = { historyFor = null },
        )
    }
}

fun nutritionMetrics(days: Map<LocalDate, NutritionDay>): List<HistoryMetric> = listOf(
    HistoryMetric(
        "Съедено", "ккал",
        value = { days[it]?.takeIf { d -> d.entries > 0 }?.eaten?.toDouble() },
        goal = { days[it]?.budget?.toDouble() },
        higherIsBetter = false,
    ),
    HistoryMetric("Белки", "г", value = { days[it]?.takeIf { d -> d.entries > 0 }?.protein?.toDouble() }, goal = { days[it]?.proteinGoal?.toDouble() }),
    HistoryMetric("Овощи и фрукты", "г", value = { days[it]?.takeIf { d -> d.entries > 0 }?.vegFruitGrams?.toDouble() }, goal = { 400.0 }),
    HistoryMetric("Сожжено", "ккал", value = { days[it]?.burned?.toDouble() }),
)

@Composable
private fun HistoryDay(uid: String, date: LocalDate, day: NutritionDay?, viewModel: CaloriesViewModel) {
    val entries by remember(uid, date) { viewModel.observeEntries(uid, date) }.collectAsStateWithLifecycle(emptyList())
    if (day == null && entries.isEmpty()) {
        Text("Нет записей за этот день.")
        return
    }
    if (day != null) {
        SectionCard(if (NutritionGamification.goalMet(day)) "В пределах цели ✅" else "Итоги дня") {
            Text("${day.eaten} / ${day.budget} ккал", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatBox("${day.protein} г", "белки")
                StatBox("${day.carbs} г", "углеводы")
                StatBox("${day.fat} г", "жиры")
                StatBox("+${NutritionGamification.xpForDay(day)}", "XP")
            }
            Text(
                "Овощи и фрукты: ${day.vegFruitGrams} г" + (day.burned?.let { " · сожжено $it ккал" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    MealType.entries.forEach { type ->
        val list = entries.filter { it.mealType == type }
        if (list.isNotEmpty()) {
            Text("${type.emoji} ${type.label} · ${list.sumOf { it.calories }.roundToInt()} ккал", style = MaterialTheme.typography.titleSmall)
            list.forEach { EntryRow(it, onClick = null) }
        }
    }
}

@Composable
private fun DayHeader(state: CaloriesUiState, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Предыдущий день") }
        Text(
            when (state.date) {
                LocalDate.now() -> "Сегодня"
                LocalDate.now().minusDays(1) -> "Вчера"
                else -> state.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(RU))
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNext, enabled = !state.isToday) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Следующий день")
        }
    }
}

@Composable
private fun SummaryCard(state: CaloriesUiState, editable: Boolean, onEditGoals: () -> Unit) {
    val budget = state.target + (state.burned ?: 0)
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                SummaryNumber(
                    "${state.target}" + if (editable) " ✏️" else "", "цель",
                    if (editable) Modifier.clickable(onClick = onEditGoals) else Modifier,
                )
                SummaryNumber("− ${state.eaten}", "съедено")
                SummaryNumber("+ ${state.burned ?: "–"}", "сожжено")
                SummaryNumber(
                    "${state.left}",
                    if (state.left >= 0) "осталось" else "сверх",
                    color = if (state.left >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            LinearProgressIndicator(
                progress = { (state.eaten.toFloat() / budget.coerceAtLeast(1)).coerceAtMost(1f) },
                color = if (state.left < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Белки ${state.protein} / ${state.goals.proteinGoal} г  ·  Углеводы ${state.carbs} г  ·  Жиры ${state.fat} г",
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.burned == null && state.isMe) {
                Text(
                    "Сожжённые калории берутся из Mi Fitness через Health Connect (разрешите во вкладке «Спорт»).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SummaryNumber(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MealHeader(type: MealType, kcal: Int, onAdd: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${type.emoji} ${type.label}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (kcal > 0) Text("$kcal ккал", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(end = 12.dp))
        if (onAdd != null) {
            IconButton(onClick = onAdd) {
                Icon(Icons.Filled.AddCircle, contentDescription = "Добавить: ${type.label}", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun EntryRow(entry: FoodEntry, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.foodName, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${entry.grams.roundToInt()} г  ·  Б ${entry.protein.roundToInt()}  У ${entry.carbs.roundToInt()}  Ж ${entry.fat.roundToInt()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("${entry.calories.roundToInt()} ккал", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LevelCard(p: NutritionProgress) {
    SectionCard("Уровень питания ${p.level} · ${p.levelTitle}") {
        LinearProgressIndicator(progress = { p.xpIntoLevel.toFloat() / p.xpLevelSpan }, modifier = Modifier.fillMaxWidth().height(10.dp))
        Text(
            "${p.xpIntoLevel} / ${p.xpLevelSpan} XP до уровня ${p.level + 1}  ·  всего ${p.xp} XP",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatBox("📝 ${p.logStreak}", "дней записей")
            StatBox("🎯 ${p.goalStreak}", "дней в цели")
            StatBox("${p.weekGoalDays}/7", "в цели за неделю")
        }
        Text(
            "XP: +10 за день с записями, +40 в пределах цели, +20 за белок, +15 за 400 г овощей и фруктов",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CoupleCard(state: CaloriesUiState) {
    val profiles = LocalProfiles.current
    val today = LocalDate.now()
    val weekStart = Gamification.weekStart(today)
    fun weekGoalDays(days: Map<LocalDate, NutritionDay>) = days.values.count { !it.date.isBefore(weekStart) && NutritionGamification.goalMet(it) }
    val mine = weekGoalDays(state.myDays)
    val theirs = weekGoalDays(state.partnerDays)
    val team = mine + theirs
    val bothDays = (0L..6L).map { weekStart.plusDays(it) }.count { d ->
        state.myDays[d]?.let(NutritionGamification::goalMet) == true && state.partnerDays[d]?.let(NutritionGamification::goalMet) == true
    }
    SectionCard("Совместная цель 💑") {
        Text("Дней в пределах цели на двоих: $team / ${NutritionGamification.TEAM_WEEKLY_GOAL_DAYS}")
        LinearProgressIndicator(
            progress = { (team.toFloat() / NutritionGamification.TEAM_WEEKLY_GOAL_DAYS).coerceAtMost(1f) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (team >= NutritionGamification.TEAM_WEEKLY_GOAL_DAYS) Text("🎉 Цель недели выполнена!")
        Text("Дней, когда оба в цели: $bothDays 🤝", style = MaterialTheme.typography.bodySmall)
        val rows = listOfNotNull(
            Triple(state.myUid, state.myProgress, state.myDays[today]),
            state.partnerUid?.let { Triple(it, state.partnerProgress, state.partnerDays[today]) },
        )
        val leader = if (mine != theirs && state.partnerUid != null) (if (mine > theirs) state.myUid else state.partnerUid) else null
        rows.forEach { (uid, progress, day) ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(profiles.byUid[uid], size = 36.dp)
                Column(Modifier.padding(start = 10.dp)) {
                    Text(
                        (if (uid == leader) "👑 " else "") + (if (uid == state.myUid) "Я" else profiles.nameOf(uid)) +
                            " · ур. ${progress?.level ?: 1}",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Сегодня: ${day?.eaten ?: 0} / ${day?.budget ?: "–"} ккал · 🎯${progress?.goalStreak ?: 0} · " +
                            "${if (uid == state.myUid) mine else theirs} дн. в цели",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalsDialog(currentKcal: Int, currentProtein: Int, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    var kcal by remember { mutableStateOf(currentKcal.toString()) }
    var protein by remember { mutableStateOf(currentProtein.toString()) }
    val k = kcal.toIntOrNull()
    val p = protein.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Мои цели") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = kcal,
                    onValueChange = { kcal = it.filter(Char::isDigit).take(4) },
                    label = { Text("Калории в день") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    supportingText = { Text("800 – 6000 ккал. Сожжённые калории добавляются сверху.") },
                )
                OutlinedTextField(
                    value = protein,
                    onValueChange = { protein = it.filter(Char::isDigit).take(3) },
                    label = { Text("Белок в день, г") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    supportingText = { Text("Обычно 1,2–2 г на кг веса") },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = k != null && k in 800..6000 && p != null && p in 20..300,
                onClick = { onSave(k!!, p!!) },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
