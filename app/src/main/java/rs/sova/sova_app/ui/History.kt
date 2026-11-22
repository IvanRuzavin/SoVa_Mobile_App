package rs.sova.sova_app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import rs.sova.sova_app.profile.PersonSwitcher
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

val RU: Locale = Locale.forLanguageTag("ru")

enum class Period(val label: String) { Week("Неделя"), Month("Месяц"), Year("Год") }

/** One thing that can be charted per day, e.g. steps or calories eaten. */
class HistoryMetric(
    val label: String,
    val unit: String,
    val value: (LocalDate) -> Double?,
    val goal: ((LocalDate) -> Double?)? = null,
    /** false = the goal is a maximum (calories eaten). */
    val higherIsBetter: Boolean = true,
    /** Whether a period total makes sense (steps: yes, sleep hours: no). */
    val showTotal: Boolean = true,
    val decimals: Int = 0,
) {
    fun isGood(date: LocalDate): Boolean {
        val v = value(date) ?: return false
        val g = goal?.invoke(date) ?: return false
        return if (higherIsBetter) v >= g else v in 1.0..g
    }

    fun format(v: Double): String = "%,.${decimals}f".format(RU, v)
}

class Bar(val label: String, val value: Double?, val good: Boolean, val onClick: (() -> Unit)?)

/** Simple clickable bar chart with an optional dashed goal line. */
@Composable
fun BarChart(bars: List<Bar>, goal: Double?, height: Dp = 160.dp, modifier: Modifier = Modifier) {
    val max = maxOf(bars.maxOfOrNull { it.value ?: 0.0 } ?: 0.0, goal ?: 0.0).takeIf { it > 0 } ?: 1.0
    val goalColor = MaterialTheme.colorScheme.tertiary
    val labelEvery = when {
        bars.size > 20 -> 5
        else -> 1
    }
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(height)
                .drawBehind {
                    if (goal != null && goal > 0) {
                        val y = size.height * (1 - (goal / max).toFloat())
                        drawLine(
                            goalColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                        )
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            bars.forEach { bar ->
                val fraction = ((bar.value ?: 0.0) / max).toFloat().coerceIn(0f, 1f)
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .let { if (bar.onClick != null) it.clickable(onClick = bar.onClick) else it },
                ) {
                    Spacer(Modifier.weight(1f - fraction + 0.0001f))
                    if (fraction > 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .weight(fraction)
                                .background(
                                    if (bar.good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                                ),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            bars.forEachIndexed { i, bar ->
                Text(
                    if (i % labelEvery == 0) bar.label else "",
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun weekDays(anchor: LocalDate): List<LocalDate> {
    val monday = anchor.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
    return (0L..6L).map { monday.plusDays(it) }
}

private fun monthDays(anchor: LocalDate): List<LocalDate> {
    val ym = YearMonth.from(anchor)
    return (1..ym.lengthOfMonth()).map { ym.atDay(it) }
}

private fun periodTitle(period: Period, anchor: LocalDate): String = when (period) {
    Period.Week -> {
        val days = weekDays(anchor)
        "${days.first().dayOfMonth}.${"%02d".format(days.first().monthValue)} – " +
            "${days.last().dayOfMonth}.${"%02d".format(days.last().monthValue)}.${days.last().year}"
    }
    Period.Month -> anchor.month.getDisplayName(TextStyle.FULL_STANDALONE, RU).replaceFirstChar { it.uppercase() } + " ${anchor.year}"
    Period.Year -> "${anchor.year}"
}

/** Bars + click targets for the week/month/year containing [anchor]. */
private fun barsFor(
    period: Period,
    anchor: LocalDate,
    metric: HistoryMetric,
    onDay: (LocalDate) -> Unit,
    onMonth: (LocalDate) -> Unit,
): Pair<List<Bar>, Double?> {
    val today = LocalDate.now()
    return when (period) {
        Period.Week, Period.Month -> {
            val days = if (period == Period.Week) weekDays(anchor) else monthDays(anchor)
            val bars = days.map { d ->
                Bar(
                    label = if (period == Period.Week) d.dayOfWeek.getDisplayName(TextStyle.SHORT, RU) else "${d.dayOfMonth}",
                    value = if (d.isAfter(today)) null else metric.value(d),
                    good = metric.isGood(d),
                    onClick = if (d.isAfter(today)) null else ({ onDay(d) }),
                )
            }
            bars to days.mapNotNull { metric.goal?.invoke(it) }.takeIf { it.isNotEmpty() }?.average()
        }
        Period.Year -> {
            val bars = (1..12).map { m ->
                val ym = YearMonth.of(anchor.year, m)
                val days = (1..ym.lengthOfMonth()).map { ym.atDay(it) }.filter { !it.isAfter(today) }
                val values = days.mapNotNull { metric.value(it) }
                val goodShare = if (values.isEmpty()) 0.0 else days.count { metric.isGood(it) }.toDouble() / values.size
                Bar(
                    label = ym.month.getDisplayName(TextStyle.NARROW_STANDALONE, RU),
                    value = values.takeIf { it.isNotEmpty() }?.average(),
                    good = goodShare >= 0.5,
                    onClick = if (days.isEmpty()) null else ({ onMonth(ym.atDay(1)) }),
                )
            }
            val goals = (1..12).flatMap { m ->
                val ym = YearMonth.of(anchor.year, m)
                (1..ym.lengthOfMonth()).mapNotNull { metric.goal?.invoke(ym.atDay(it)) }
            }
            bars to goals.takeIf { it.isNotEmpty() }?.average()
        }
    }
}

/** Compact "this week" chart for the main tabs. Tap opens the full history. */
@Composable
fun WeekPreviewCard(title: String, metric: HistoryMetric, onOpen: () -> Unit) {
    val (bars, goal) = barsFor(Period.Week, LocalDate.now(), metric, onDay = { onOpen() }, onMonth = { onOpen() })
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("История ›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            BarChart(bars.map { Bar(it.label, it.value, it.good, onOpen) }, goal, height = 80.dp)
        }
    }
}

/**
 * Full-screen history: Week / Month / Year for one person, several metrics.
 * Year → tap a month → Month → tap a day → day details (provided by the caller).
 */
@Composable
fun HistoryScreen(
    title: String,
    selectedUid: String,
    onSelectUid: (String) -> Unit,
    metrics: List<HistoryMetric>,
    dayDetail: @Composable (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var period by remember { mutableStateOf(Period.Week) }
    var anchor by remember { mutableStateOf(LocalDate.now()) }
    var metricIndex by remember { mutableIntStateOf(0) }
    var day by remember { mutableStateOf<LocalDate?>(null) }
    val metric = metrics[metricIndex.coerceIn(0, metrics.lastIndex)]

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(enabled = day != null) { day = null }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (day != null) {
                        IconButton(onClick = { day = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
                    } else {
                        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Закрыть") }
                    }
                    Text(
                        day?.let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.FULL, RU)} ${it.year}" } ?: title,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PersonSwitcher(selectedUid, onSelectUid)
                    val selectedDay = day
                    if (selectedDay != null) {
                        dayDetail(selectedDay)
                        return@Column
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        Period.entries.forEachIndexed { i, p ->
                            SegmentedButton(
                                selected = p == period,
                                onClick = { period = p },
                                shape = SegmentedButtonDefaults.itemShape(i, Period.entries.size),
                                label = { Text(p.label) },
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        metrics.forEachIndexed { i, m ->
                            FilterChip(selected = i == metricIndex, onClick = { metricIndex = i }, label = { Text(m.label) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { anchor = shift(anchor, period, -1) }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Назад")
                        }
                        Text(
                            periodTitle(period, anchor),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        val next = shift(anchor, period, 1)
                        IconButton(onClick = { anchor = next }, enabled = !isFuturePeriod(next, period)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Вперёд")
                        }
                    }
                    val (bars, goal) = barsFor(
                        period, anchor, metric,
                        onDay = { day = it },
                        onMonth = {
                            anchor = it
                            period = Period.Month
                        },
                    )
                    BarChart(bars, goal, height = 200.dp)
                    Text(
                        when (period) {
                            Period.Year -> "Столбик = среднее за день в месяце. Нажмите на месяц, чтобы открыть его."
                            else -> "Нажмите на день, чтобы увидеть подробности." + if (goal != null) " Пунктир — цель." else ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PeriodSummary(period, anchor, metric)
                }
            }
        }
    }
}

private fun shift(anchor: LocalDate, period: Period, by: Long): LocalDate = when (period) {
    Period.Week -> anchor.plusWeeks(by)
    Period.Month -> anchor.plusMonths(by)
    Period.Year -> anchor.plusYears(by)
}

private fun isFuturePeriod(anchor: LocalDate, period: Period): Boolean {
    val today = LocalDate.now()
    return when (period) {
        Period.Week -> weekDays(anchor).first().isAfter(today)
        Period.Month -> YearMonth.from(anchor).isAfter(YearMonth.from(today))
        Period.Year -> anchor.year > today.year
    }
}

@Composable
private fun PeriodSummary(period: Period, anchor: LocalDate, metric: HistoryMetric) {
    val today = LocalDate.now()
    val days = when (period) {
        Period.Week -> weekDays(anchor)
        Period.Month -> monthDays(anchor)
        Period.Year -> (1..12).flatMap { m -> YearMonth.of(anchor.year, m).let { ym -> (1..ym.lengthOfMonth()).map { ym.atDay(it) } } }
    }.filter { !it.isAfter(today) }
    val values = days.mapNotNull { d -> metric.value(d)?.let { d to it } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (values.isEmpty()) {
                Text("Нет данных за этот период")
                return@Column
            }
            val unit = if (metric.unit.isNotEmpty()) " ${metric.unit}" else ""
            if (metric.showTotal) SummaryLine("Всего", metric.format(values.sumOf { it.second }) + unit)
            SummaryLine("В среднем за день", metric.format(values.map { it.second }.average()) + unit)
            val best = if (metric.higherIsBetter) values.maxBy { it.second } else values.filter { it.second > 0 }.minByOrNull { it.second }
            if (best != null) {
                SummaryLine(
                    if (metric.higherIsBetter) "Лучший день" else "Самый лёгкий день",
                    "${best.first.dayOfMonth}.${"%02d".format(best.first.monthValue)} — ${metric.format(best.second)}$unit",
                )
            }
            if (metric.goal != null) {
                SummaryLine("Дней с целью", "${days.count { metric.isGood(it) }} из ${values.size}")
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}
