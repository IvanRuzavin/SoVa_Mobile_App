package rs.sova.sova_app.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Add (initial.id empty) or edit a product. Shows the product's price history. */
@Composable
fun ProductDialog(
    initial: Product,
    priceHistory: List<Pair<Date, Long>>,
    onSave: (Product) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var quantity by rememberSaveable { mutableStateOf(initial.quantity) }
    var category by rememberSaveable { mutableStateOf(initial.category) }
    var needed by rememberSaveable { mutableStateOf(initial.needed) }
    var oneOff by rememberSaveable { mutableStateOf(initial.oneOff) }
    var suggesting by remember { mutableStateOf(false) }
    var suggestError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isEmpty()) "Новый продукт" else "Продукт") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    trailingIcon = if (ProductSuggester.isAvailable) {
                        {
                            if (suggesting) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                IconButton(
                                    enabled = name.isNotBlank(),
                                    onClick = {
                                        suggesting = true
                                        suggestError = null
                                        scope.launch {
                                            try {
                                                category = ProductSuggester.suggestCategory(name.trim())
                                            } catch (e: Exception) {
                                                suggestError = e.localizedMessage ?: "Не удалось получить подсказку"
                                            } finally {
                                                suggesting = false
                                            }
                                        }
                                    },
                                ) { Icon(Icons.Filled.AutoAwesome, contentDescription = "Подобрать категорию") }
                            }
                        }
                    } else null,
                    supportingText = suggestError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it },
                    label = { Text("Количество / заметка") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Категория", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Categories.all.forEach { c ->
                        FilterChip(selected = c == category, onClick = { category = c }, label = { Text(c) })
                    }
                }
                LabeledCheckbox("Нужно купить", needed) { needed = it }
                LabeledCheckbox("Разовая покупка (удалить после покупки)", oneOff) { oneOff = it }
                if (priceHistory.isNotEmpty()) {
                    Text("История цен", style = MaterialTheme.typography.labelLarge)
                    val fmt = SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("ru"))
                    priceHistory.takeLast(6).reversed().forEach { (date, price) ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(fmt.format(date), modifier = Modifier.weight(1f))
                            Text(formatDinars(price))
                        }
                    }
                    if (priceHistory.size >= 2) {
                        val first = priceHistory.first().second
                        val last = priceHistory.last().second
                        if (first > 0) {
                            val change = (last - first) * 100.0 / first
                            Text(
                                "С ${fmt.format(priceHistory.first().first)}: " +
                                    (if (change >= 0) "+" else "") + "%.0f%%".format(change),
                                color = if (change > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Удалить продукт", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            name = name, quantity = quantity, category = category,
                            needed = needed, oneOff = oneOff,
                            bought = if (needed) initial.bought else false,
                        )
                    )
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun LabeledCheckbox(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}
