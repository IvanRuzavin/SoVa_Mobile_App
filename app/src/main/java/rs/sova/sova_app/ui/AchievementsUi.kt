package rs.sova.sova_app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import rs.sova.sova_app.activity.Achievement

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
fun StatBox(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun AchievementsCard(achievements: List<Achievement>, onShowAll: () -> Unit) {
    val unlocked = achievements.filter { it.unlocked }
    SectionCard("Достижения ${unlocked.size}/${achievements.size} 🏅") {
        LinearProgressIndicator(
            progress = { unlocked.size.toFloat() / achievements.size.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (unlocked.isNotEmpty()) {
            Text(unlocked.joinToString(" ") { it.emoji }, style = MaterialTheme.typography.titleLarge)
        }
        Text("Почти получено:", style = MaterialTheme.typography.labelLarge)
        achievements.filter { !it.unlocked }.sortedByDescending { it.progress }.take(3).forEach { AchievementRow(it) }
        TextButton(onClick = onShowAll, modifier = Modifier.align(Alignment.End)) { Text("Все достижения") }
    }
}

@Composable
fun AchievementRow(a: Achievement) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(a.emoji, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.alpha(if (a.unlocked) 1f else 0.35f))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(a.title, fontWeight = if (a.unlocked) FontWeight.Bold else FontWeight.Normal)
            Text(a.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!a.unlocked) {
                LinearProgressIndicator(progress = { a.progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                Text(a.progressText, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (a.unlocked) Text("✅")
    }
}

@Composable
fun AchievementsDialog(title: String, achievements: List<Achievement>, onDismiss: () -> Unit) {
    var filter by remember { mutableStateOf<String?>(null) }
    val categories = achievements.map { it.category }.distinct()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Закрыть") }
                    Text(
                        "$title ${achievements.count { it.unlocked }}/${achievements.size}",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Все") })
                    categories.forEach { c ->
                        FilterChip(selected = filter == c, onClick = { filter = c }, label = { Text(c) })
                    }
                }
                val shown = achievements.filter { filter == null || it.category == filter }
                    .sortedWith(compareByDescending<Achievement> { it.unlocked }.thenByDescending { it.progress })
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    items(shown, key = { it.category + it.title }) { AchievementRow(it) }
                }
            }
        }
    }
}
