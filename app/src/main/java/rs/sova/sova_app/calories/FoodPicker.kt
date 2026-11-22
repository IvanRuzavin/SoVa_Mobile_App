package rs.sova.sova_app.calories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

private const val RECENT = "Недавние"

/** Full-screen food search. Stays open so several ingredients can be added to one meal. */
@Composable
fun FoodPicker(
    mealType: MealType,
    recentFoods: List<Food>,
    customFoods: List<Food>,
    onAdd: (Food, Double) -> Unit,
    onSaveCustomFood: (Food) -> Unit,
    onDeleteCustomFood: (Food) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(if (recentFoods.isNotEmpty()) RECENT else "") }
    var selected by remember { mutableStateOf<Food?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Food?>(null) }
    var addedCount by remember { mutableIntStateOf(0) }
    var lastAdded by remember { mutableStateOf<String?>(null) }

    val allFoods = customFoods + FoodDatabase.foods
    val shown = remember(query, category, recentFoods, customFoods) {
        val q = CaloriesViewModel.normalize(query.trim())
        when {
            q.isNotEmpty() -> allFoods.filter { CaloriesViewModel.normalize(it.name).contains(q) }
                // Names starting with the query first.
                .sortedBy { if (CaloriesViewModel.normalize(it.name).startsWith(q)) 0 else 1 }
            category == RECENT -> recentFoods
            category == FoodDatabase.CUSTOM -> customFoods
            category.isNotEmpty() -> FoodDatabase.foods.filter { it.category == category }
            else -> allFoods
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.imePadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Закрыть") }
                    Column(Modifier.weight(1f)) {
                        Text("${mealType.emoji} ${mealType.label}", style = MaterialTheme.typography.titleLarge)
                        lastAdded?.let {
                            Text("✓ $it (добавлено: $addedCount)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("Готово") }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Поиск среди ${allFoods.size} продуктов") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Очистить") } }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val chips = buildList {
                        if (recentFoods.isNotEmpty()) add(RECENT)
                        add(FoodDatabase.CUSTOM)
                        addAll(FoodDatabase.categories)
                    }
                    chips.forEach { c ->
                        FilterChip(
                            selected = category == c && query.isBlank(),
                            onClick = {
                                category = if (category == c) "" else c
                                query = ""
                            },
                            label = { Text(c) },
                        )
                    }
                }
                AssistChip(
                    onClick = { creating = true },
                    label = { Text("Создать свой продукт") },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                if (shown.isEmpty()) {
                    Text(
                        if (category == FoodDatabase.CUSTOM) "Своих продуктов пока нет. Создайте продукт по этикетке."
                        else "Ничего не найдено. Создайте свой продукт (значения — на этикетке).",
                        modifier = Modifier.padding(24.dp),
                    )
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.id + it.name }) { food ->
                        FoodRow(food, onClick = { selected = food }, onDelete = if (food.custom) ({ deleting = food }) else null)
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    selected?.let { food ->
        AmountDialog(
            food = food,
            initialGrams = null,
            onConfirm = { grams ->
                onAdd(food, grams)
                addedCount++
                lastAdded = "${food.name}, ${grams.roundToInt()} г"
                selected = null
                query = ""
            },
            onDismiss = { selected = null },
        )
    }
    if (creating) {
        CustomFoodDialog(
            initialName = query.trim(),
            onSave = {
                onSaveCustomFood(it)
                creating = false
                category = FoodDatabase.CUSTOM
                query = ""
            },
            onDismiss = { creating = false },
        )
    }
    deleting?.let { food ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить «${food.name}»?") },
            text = { Text("Продукт удалится на обоих телефонах. Уже записанные приёмы пищи не изменятся.") },
            confirmButton = { TextButton(onClick = { onDeleteCustomFood(food); deleting = null }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun FoodRow(food: Food, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(food.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${food.kcal.roundToInt()} ккал / 100 г  ·  Б ${fmt(food.protein)}  У ${fmt(food.carbs)}  Ж ${fmt(food.fat)}" +
                    if (food.pieceGrams > 0) "  ·  1 ${food.pieceName} = ${food.pieceGrams} г" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Удалить продукт") }
        }
    }
}

private fun fmt(value: Double) = if (value >= 10 || value == value.roundToInt().toDouble()) "${value.roundToInt()}" else "%.1f".format(value)

/** Pick an amount in grams (with shortcuts for pieces). Also used to edit an existing entry. */
@Composable
fun AmountDialog(
    food: Food,
    initialGrams: Double?,
    onConfirm: (Double) -> Unit,
    onDismiss: () -> Unit,
    mealType: MealType? = null,
    onMealTypeChange: ((MealType) -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val defaultGrams = initialGrams ?: if (food.pieceGrams > 0) food.pieceGrams.toDouble() else 100.0
    var text by rememberSaveable { mutableStateOf(defaultGrams.roundToInt().toString()) }
    val grams = text.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(food.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Количество (г или мл)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val presets = buildList {
                        if (food.pieceGrams > 0) {
                            listOf(1, 2, 3).forEach { n -> add("$n ${food.pieceName}" to food.pieceGrams * n) }
                        }
                        listOf(50, 100, 150, 200, 250).forEach { add("$it г" to it) }
                    }
                    presets.forEach { (label, value) ->
                        AssistChip(onClick = { text = value.toString() }, label = { Text(label) })
                    }
                }
                if (grams != null) {
                    val factor = grams / 100
                    Text(
                        "${(food.kcal * factor).roundToInt()} ккал",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Белки ${fmt(food.protein * factor)} г · Углеводы ${fmt(food.carbs * factor)} г · Жиры ${fmt(food.fat * factor)} г",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (mealType != null && onMealTypeChange != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MealType.entries.forEach { t ->
                            FilterChip(selected = t == mealType, onClick = { onMealTypeChange(t) }, label = { Text("${t.emoji} ${t.label}") })
                        }
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Удалить из дневника", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = grams != null && grams > 0, onClick = { onConfirm(grams!!) }) {
                Text(if (initialGrams == null) "Добавить" else "Сохранить")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun CustomFoodDialog(initialName: String, onSave: (Food) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var kcal by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var pieceGrams by rememberSaveable { mutableStateOf("") }
    var pieceName by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Свой продукт") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Перепишите значения на 100 г с этикетки.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Название") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                DecimalField("ккал / 100 г", kcal) { kcal = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DecimalField("Белки", protein, Modifier.weight(1f)) { protein = it }
                    DecimalField("Углев.", carbs, Modifier.weight(1f)) { carbs = it }
                    DecimalField("Жиры", fat, Modifier.weight(1f)) { fat = it }
                }
                Text("Необязательно: одна штука / порция", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DecimalField("Граммы", pieceGrams, Modifier.weight(1f)) { pieceGrams = it }
                    OutlinedTextField(
                        value = pieceName, onValueChange = { pieceName = it.take(15) },
                        label = { Text("Назв., напр. шт") }, singleLine = true, modifier = Modifier.weight(1.5f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && kcal.toDoubleOrNull() != null,
                onClick = {
                    val piece = pieceGrams.toDoubleOrNull()?.roundToInt() ?: 0
                    onSave(
                        Food(
                            name = name.trim(),
                            category = FoodDatabase.CUSTOM,
                            kcal = kcal.toDoubleOrNull() ?: 0.0,
                            protein = protein.toDoubleOrNull() ?: 0.0,
                            carbs = carbs.toDoubleOrNull() ?: 0.0,
                            fat = fat.toDoubleOrNull() ?: 0.0,
                            pieceGrams = piece,
                            pieceName = if (piece > 0) pieceName.ifBlank { "порция" } else "",
                            custom = true,
                        )
                    )
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun DecimalField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }.take(6)) },
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}
