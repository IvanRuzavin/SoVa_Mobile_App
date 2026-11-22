package rs.sova.sova_app.calories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import rs.sova.sova_app.ui.StatBox
import java.time.LocalDate
import kotlin.math.roundToInt

/** "Меню дня": one suggested recipe per meal. */
@Composable
fun MenuCard(
    date: LocalDate,
    menu: Map<MealType, Recipe>,
    onOpen: (Recipe) -> Unit,
    onAllToShopping: () -> Unit,
    onPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (menu.isEmpty()) return
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Меню дня 🦉", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "день ${MealPlanner.dayInCycle(date) + 1} из ${MealPlanner.CYCLE_DAYS}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MealType.entries.forEach { type ->
                val recipe = menu[type] ?: return@forEach
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(recipe) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(type.emoji, style = MaterialTheme.typography.titleLarge)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(type.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(recipe.name, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("${recipe.kcal.roundToInt()} ккал", style = MaterialTheme.typography.labelLarge)
                }
            }
            HorizontalDivider()
            val total = menu.values.sumOf { it.kcal }.roundToInt()
            Text(
                "Всего на человека: $total ккал · Б ${menu.values.sumOf { it.protein }.roundToInt()} г · " +
                    "У ${menu.values.sumOf { it.carbs }.roundToInt()} г · Ж ${menu.values.sumOf { it.fat }.roundToInt()} г",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onAllToShopping) { Text("🛒 День в покупки") }
                Button(onClick = onPlan) { Text("📅 План на 2 недели") }
            }
        }
    }
}

/** Full recipe: nutrition per serving, ingredients for N servings, steps and actions. */
@Composable
fun RecipeDialog(
    recipe: Recipe,
    canLog: Boolean,
    notice: String?,
    onAddToShopping: (servings: Int) -> Unit,
    onLog: () -> Unit,
    onSwap: () -> Unit,
    onDismiss: () -> Unit,
) {
    var servings by rememberSaveable { mutableIntStateOf(2) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Закрыть") }
                    Text(
                        "${recipe.mealType.emoji} ${recipe.mealType.label} · ⏱ ${recipe.minutes} мин",
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(recipe.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("На одну порцию:", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        StatBox("${recipe.kcal.roundToInt()}", "ккал")
                        StatBox("${recipe.protein.roundToInt()} г", "белки")
                        StatBox("${recipe.carbs.roundToInt()} г", "углеводы")
                        StatBox("${recipe.fat.roundToInt()} г", "жиры")
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Ингредиенты на", modifier = Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleSmall)
                        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                            (1..4).forEach { n ->
                                SegmentedButton(
                                    selected = servings == n,
                                    onClick = { servings = n },
                                    shape = SegmentedButtonDefaults.itemShape(n - 1, 4),
                                    label = { Text("$n") },
                                )
                            }
                        }
                    }
                    recipe.ingredients.forEach { ing ->
                        val food = ing.food
                        val grams = ing.grams * servings
                        val pieces = food?.takeIf { it.pieceGrams > 0 && it.pieceName in setOf("шт", "яйцо") }
                            ?.let { " (≈${"%.1f".format(grams / it.pieceGrams).removeSuffix(",0").removeSuffix(".0")} шт)" }.orEmpty()
                        Row(Modifier.fillMaxWidth()) {
                            Text(ing.foodName, modifier = Modifier.weight(1f))
                            Text("${grams.roundToInt()} г$pieces", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    HorizontalDivider()
                    Text("Приготовление", style = MaterialTheme.typography.titleSmall)
                    recipe.steps.forEachIndexed { index, step ->
                        Row {
                            Text("${index + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
                            Text(step)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
                    Button(onClick = { onAddToShopping(servings) }, modifier = Modifier.fillMaxWidth()) {
                        Text("🛒 Купить продукты ($servings порц.)")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canLog) {
                            OutlinedButton(onClick = onLog, modifier = Modifier.weight(1f)) { Text("📝 Съел(а) порцию") }
                        }
                        OutlinedButton(onClick = onSwap, modifier = Modifier.weight(1f)) { Text("🔄 Другой вариант") }
                    }
                }
            }
        }
    }
}
