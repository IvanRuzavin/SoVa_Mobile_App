package rs.sova.sova_app.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import rs.sova.sova_app.profile.LocalProfiles
import rs.sova.sova_app.ui.Bar
import rs.sova.sova_app.ui.BarChart
import rs.sova.sova_app.ui.RU
import java.text.SimpleDateFormat
import java.time.YearMonth
import java.time.format.TextStyle

@Composable
fun ShoppingScreen(modifier: Modifier = Modifier, viewModel: ShoppingViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profiles = LocalProfiles.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Product?>(null) }
    var finishing by remember { mutableStateOf(false) }
    var openTrip by remember { mutableStateOf<Trip?>(null) }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Купить (${state.neededCount})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Все продукты") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("История") })
            }
            state.error?.let {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::dismissError) { Text("OK") }
                }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                tab == 0 -> ToBuyTab(
                    state = state,
                    onToggleBought = viewModel::toggleBought,
                    onEdit = { editing = it },
                    onFinish = { finishing = true },
                )
                tab == 1 -> CatalogTab(
                    state = state,
                    onQuery = viewModel::setQuery,
                    onToggleNeeded = viewModel::toggleNeeded,
                    onEdit = { editing = it },
                    onAddDefaults = viewModel::addDefaultProducts,
                )
                else -> HistoryTab(state, onOpenTrip = { openTrip = it })
            }
        }
        if (tab != 2) {
            FloatingActionButton(
                onClick = { editing = Product(needed = tab == 0) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) { Icon(Icons.Filled.Add, contentDescription = "Добавить продукт") }
        }
    }

    editing?.let { product ->
        ProductDialog(
            initial = product,
            priceHistory = if (product.id.isEmpty()) emptyList() else state.priceHistory(product),
            onSave = { viewModel.save(it); editing = null },
            onDelete = if (product.id.isEmpty()) null else ({ viewModel.delete(product); editing = null }),
            onDismiss = { editing = null },
        )
    }
    if (finishing) {
        FinishTripDialog(
            bought = state.bought,
            onDismiss = { finishing = false },
            onSave = { prices, total ->
                viewModel.finishTrip(prices, total, profiles.me?.name.orEmpty())
                finishing = false
            },
        )
    }
    openTrip?.let { trip ->
        TripDialog(
            trip = trip,
            state = state,
            byName = trip.by,
            onDelete = { viewModel.deleteTrip(trip); openTrip = null },
            onDismiss = { openTrip = null },
        )
    }
}

@Composable
private fun ToBuyTab(
    state: ShoppingUiState,
    onToggleBought: (Product) -> Unit,
    onEdit: (Product) -> Unit,
    onFinish: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (state.toBuy.isEmpty()) {
            EmptyState("Всё куплено 🎉\nОтметьте продукты во вкладке «Все продукты» или нажмите +.")
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 88.dp)) {
                groupedItems(state.toBuy) { p ->
                    ProductRow(p, checked = p.bought, strikeThrough = p.bought, onCheck = { onToggleBought(p) }, onClick = { onEdit(p) })
                }
            }
        }
        if (state.bought.isNotEmpty()) {
            Button(
                onClick = onFinish,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 88.dp, bottom = 12.dp),
            ) { Text("Завершить покупки (${state.bought.size})") }
        }
    }
}

@Composable
private fun CatalogTab(
    state: ShoppingUiState,
    onQuery: (String) -> Unit,
    onToggleNeeded: (Product) -> Unit,
    onEdit: (Product) -> Unit,
    onAddDefaults: () -> Unit,
) {
    if (state.catalogEmpty) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Список продуктов пуст.", textAlign = TextAlign.Center)
            Button(onClick = onAddDefaults) { Text("Добавить ~40 популярных продуктов") }
            Text("…или нажмите +, чтобы добавить свой.", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            placeholder = { Text("Поиск продуктов") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 88.dp)) {
            groupedItems(state.catalog) { p ->
                ProductRow(p, checked = p.needed, strikeThrough = false, onCheck = { onToggleNeeded(p) }, onClick = { onEdit(p) })
            }
        }
    }
}

private fun LazyListScope.groupedItems(
    groups: List<Pair<String, List<Product>>>,
    row: @Composable (Product) -> Unit,
) {
    groups.forEach { (category, products) ->
        item(key = "header-$category") {
            Text(
                category,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            )
        }
        items(products, key = { it.id }) { row(it) }
    }
}

@Composable
private fun ProductRow(
    product: Product,
    checked: Boolean,
    strikeThrough: Boolean,
    onCheck: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onCheck() })
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                product.name + if (product.quantity.isNotBlank()) " · ${product.quantity}" else "",
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (strikeThrough) TextDecoration.LineThrough else null,
                color = if (strikeThrough) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            val details = listOfNotNull(
                product.lastPrice?.let { "в прошлый раз ${formatDinars(it)}" },
                "разовая".takeIf { product.oneOff },
            )
            if (details.isNotEmpty()) {
                Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center)
    }
}

/** Enter what each bought item cost (prefilled with last price) and the receipt total. */
@Composable
private fun FinishTripDialog(
    bought: List<Product>,
    onDismiss: () -> Unit,
    onSave: (Map<String, Long?>, Long) -> Unit,
) {
    val prices = remember { mutableStateMapOf<String, String>().apply { bought.forEach { put(it.id, it.lastPrice?.toString() ?: "") } } }
    var receiptTotal by remember { mutableStateOf("") }
    val sum = prices.values.sumOf { it.toLongOrNull() ?: 0L }
    val total = receiptTotal.toLongOrNull() ?: sum

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Покупки завершены") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Укажите цены (необязательно) — так можно будет сравнивать покупки.",
                    style = MaterialTheme.typography.bodySmall,
                )
                bought.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, modifier = Modifier.weight(1f))
                        OutlinedTextField(
                            value = prices[p.id].orEmpty(),
                            onValueChange = { prices[p.id] = it.filter(Char::isDigit).take(7) },
                            placeholder = { Text("дин.") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(110.dp),
                        )
                    }
                }
                HorizontalDivider()
                Text("Сумма по товарам: ${formatDinars(sum)}")
                OutlinedTextField(
                    value = receiptTotal,
                    onValueChange = { receiptTotal = it.filter(Char::isDigit).take(8) },
                    label = { Text("Итого по чеку (если отличается)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Итого: ${formatDinars(total)}", fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(prices.mapValues { it.value.toLongOrNull() }, total) }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun HistoryTab(state: ShoppingUiState, onOpenTrip: (Trip) -> Unit) {
    if (state.trips.isEmpty()) {
        EmptyState("Здесь появится история покупок.\nНажмите «Завершить покупки» после похода в магазин и укажите цены.")
        return
    }
    val thisMonth = YearMonth.now()
    val months = (5 downTo 0).map { thisMonth.minusMonths(it.toLong()) }
    val dateFormat = SimpleDateFormat("EEEE, d MMMM", RU)
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Расходы по месяцам", style = MaterialTheme.typography.titleMedium)
                    val current = state.monthTotal(thisMonth)
                    val previous = state.monthTotal(thisMonth.minusMonths(1))
                    Text("Этот месяц: ${formatDinars(current)}", fontWeight = FontWeight.Bold)
                    if (previous > 0) {
                        val change = (current - previous) * 100.0 / previous
                        Text(
                            "Прошлый месяц: ${formatDinars(previous)} (" + (if (change >= 0) "+" else "") + "%.0f%%)".format(change),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    BarChart(
                        bars = months.map { m ->
                            Bar(m.month.getDisplayName(TextStyle.SHORT_STANDALONE, RU), state.monthTotal(m).toDouble(), good = m == thisMonth, onClick = null)
                        },
                        goal = null,
                        height = 120.dp,
                    )
                }
            }
        }
        items(state.trips, key = { it.id }) { trip ->
            Card(Modifier.fillMaxWidth().clickable { onOpenTrip(trip) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(dateFormat.format(trip.date).replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${trip.items.size} продукт(ов)" + if (trip.by.isNotBlank()) " · ${trip.by}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(formatDinars(trip.total), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun TripDialog(trip: Trip, state: ShoppingUiState, byName: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(SimpleDateFormat("d MMMM yyyy, HH:mm", RU).format(trip.date)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (byName.isNotBlank()) Text("Покупал(а): $byName", style = MaterialTheme.typography.bodySmall)
                trip.items.forEach { item ->
                    val previous = state.previousPrice(trip, item)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.name, modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(item.price?.let { formatDinars(it) } ?: "—")
                            if (item.price != null && previous != null && previous > 0 && previous != item.price) {
                                val change = (item.price - previous) * 100.0 / previous
                                Text(
                                    (if (change > 0) "▲ +" else "▼ ") + "%.0f%%".format(change),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (change > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("Итого: ${formatDinars(trip.total)}", fontWeight = FontWeight.Bold)
                if (confirmDelete) {
                    TextButton(onClick = onDelete) { Text("Точно удалить?", color = MaterialTheme.colorScheme.error) }
                } else {
                    TextButton(onClick = { confirmDelete = true }) { Text("Удалить запись", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}
