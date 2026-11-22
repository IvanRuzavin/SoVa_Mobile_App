package rs.sova.sova_app.calories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import rs.sova.sova_app.ui.RU
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.roundToInt

private typealias Slot = Pair<LocalDate, MealType>

/**
 * Plan 1–2 weeks of the suggested menu ahead: untick or swap recipes, then put all ingredients
 * (merged, for N servings) on the shared shopping list in one go.
 */
@Composable
fun PlanDialog(
    startDate: LocalDate,
    swaps: Map<Slot, Int>,
    notice: String?,
    onSwap: (LocalDate, MealType) -> Unit,
    onAddToShopping: (List<Recipe>, Int) -> Unit,
    onDismissNotice: () -> Unit,
    onDismiss: () -> Unit,
) {
    var days by rememberSaveable { mutableIntStateOf(14) }
    var servings by rememberSaveable { mutableIntStateOf(2) }
    var excluded by remember { mutableStateOf(setOf<Slot>()) }
    var openSlot by remember { mutableStateOf<Slot?>(null) }
    var showList by remember { mutableStateOf(false) }

    val dates = (0 until days).map { startDate.plusDays(it.toLong()) }
    val plan: Map<LocalDate, Map<MealType, Recipe>> = remember(startDate, days, swaps) {
        dates.associateWith { d -> MealPlanner.dayMenu(d, MealType.entries.associateWith { swaps[d to it] ?: 0 }) }
    }
    val selected = plan.flatMap { (d, menu) -> menu.filterKeys { (d to it) !in excluded }.values }
    val needs = remember(selected, servings) { RecipeShopping.needsFor(selected, servings) }
    val allSlots = plan.flatMap { (d, menu) -> menu.keys.map { d to it } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Закрыть") }
                    Text("План питания и покупок", style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(7 to "1 неделя", 14 to "2 недели").forEachIndexed { i, (n, label) ->
                            SegmentedButton(
                                selected = days == n,
                                onClick = { days = n },
                                shape = SegmentedButtonDefaults.itemShape(i, 2),
                                label = { Text(label) },
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Порций:", modifier = Modifier.padding(end = 8.dp))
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
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = excluded.isEmpty(), onClick = { excluded = emptySet() }, label = { Text("Выбрать всё") })
                        FilterChip(selected = false, onClick = { excluded = allSlots.toSet() }, label = { Text("Снять всё") })
                        MealType.entries.forEach { type ->
                            val typeSlots = allSlots.filter { it.second == type }
                            val on = typeSlots.none { it in excluded }
                            FilterChip(
                                selected = on,
                                onClick = { excluded = if (on) excluded + typeSlots else excluded - typeSlots.toSet() },
                                label = { Text("${type.emoji} ${type.label}") },
                            )
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    plan.forEach { (date, menu) ->
                        item(key = "day-$date") {
                            val slots = menu.keys.map { date to it }
                            val state = when {
                                slots.none { it in excluded } -> ToggleableState.On
                                slots.all { it in excluded } -> ToggleableState.Off
                                else -> ToggleableState.Indeterminate
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TriStateCheckbox(state = state, onClick = {
                                    excluded = if (state == ToggleableState.On) excluded + slots else excluded - slots.toSet()
                                })
                                Text(
                                    date.dayOfWeek.getDisplayName(TextStyle.FULL, RU).replaceFirstChar { it.uppercase() } +
                                        ", ${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.FULL, RU)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        items(menu.entries.toList(), key = { "$date-${it.key}" }) { (type, recipe) ->
                            val slot = date to type
                            val on = slot !in excluded
                            Row(Modifier.fillMaxWidth().padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = on, onCheckedChange = { excluded = if (on) excluded + slot else excluded - slot })
                                Column(Modifier.weight(1f).clickable { openSlot = slot }) {
                                    Text(
                                        "${type.emoji} ${recipe.name}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        textDecoration = if (on) null else TextDecoration.LineThrough,
                                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "${recipe.kcal.roundToInt()} ккал · ${recipe.minutes} мин",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onSwap(date, type) }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Другой вариант")
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Рецептов: ${selected.size} · продуктов: ${needs.size}",
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showList = !showList }) { Text(if (showList) "Скрыть список" else "Показать список") }
                    }
                    if (showList) {
                        Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                            needs.sortedWith(compareBy({ rs.sova.sova_app.shopping.Categories.order(it.category) }, { it.name })).forEach { need ->
                                Row(Modifier.fillMaxWidth()) {
                                    Text(need.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text(need.note.removePrefix("для рецептов: "), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (days == 14) {
                        Text(
                            "Совет: свежую рыбу, зелень и ягоды на вторую неделю лучше докупить позже или взять замороженными.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    notice?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            TextButton(onClick = onDismissNotice) { Text("OK") }
                        }
                    }
                    Button(
                        onClick = { onAddToShopping(selected, servings) },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("🛒 Добавить всё в покупки") }
                }
            }
        }
    }

    openSlot?.let { slot ->
        plan[slot.first]?.get(slot.second)?.let { recipe ->
            RecipeDialog(
                recipe = recipe,
                canLog = false,
                notice = null,
                onAddToShopping = { n -> onAddToShopping(listOf(recipe), n) },
                onLog = {},
                onSwap = { onSwap(slot.first, slot.second) },
                onDismiss = { openSlot = null },
            )
        }
    }
}
