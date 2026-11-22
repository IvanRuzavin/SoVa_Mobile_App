package rs.sova.sova_app.activity

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun fmt(n: Number) = "%,d".format(RU, n.toLong())
fun formatMinutes(minutes: Long) = "${minutes / 60} ч ${"%02d".format(minutes % 60)} мин"

@Composable
fun ActivityScreen(modifier: Modifier = Modifier, viewModel: ActivityViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profiles = LocalProfiles.current
    val context = LocalContext.current
    var selectedUid by rememberSaveable { mutableStateOf(profiles.myUid) }
    var historyFor by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { viewModel.refresh(force = true) }
    val requestPermissions = { permissionLauncher.launch(viewModel.healthPermissions) }
    val isMe = selectedUid == profiles.myUid
    val openHealthConnectSettings = {
        context.startActivity(
            Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${HealthRepository.PROVIDER_PACKAGE}".toUri(),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // Re-read Health Connect when the tab/app comes back to the foreground (throttled to once a minute).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }

    // Opens Mi Fitness so it syncs with the band and pushes fresh data into Health Connect;
    // SoVa re-reads when you come back (see ActivityViewModel.onResumed).
    val openMiFitness = {
        val launch = context.packageManager.getLaunchIntentForPackage(MI_FITNESS_PACKAGE)
        if (launch != null) {
            viewModel.onMiFitnessOpened()
            context.startActivity(launch)
        } else {
            context.startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=$MI_FITNESS_PACKAGE".toUri()))
        }
    }

    Column(modifier.fillMaxSize()) {
        PersonSwitcher(selectedUid, { selectedUid = it }, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        Box(Modifier.fillMaxSize()) {
            when {
                !isMe -> {
                    val progress = state.partnerProgress
                    if (progress == null) {
                        SetupMessage(
                            "${profiles.nameOf(selectedUid)} ещё не синхронизировал(а) данные.\nОни появятся после открытия вкладки «Спорт» на втором телефоне.",
                        )
                    } else {
                        Dashboard(state, progress, isMe = false, onSetGoal = {}, onGrantMore = {}, onOpenHistory = { historyFor = selectedUid })
                    }
                }
                state.status == null && state.error != null -> SetupMessage(
                    text = state.error!!,
                    button = "Повторить",
                    onClick = { viewModel.refresh(force = true) },
                    secondaryButton = "Настройки Health Connect",
                    onSecondary = openHealthConnectSettings,
                )
                state.status == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.status == HealthStatus.Unavailable || state.status == HealthStatus.NeedsProviderUpdate -> SetupMessage(
                    text = if (state.status == HealthStatus.Unavailable) {
                        "Health Connect недоступен на этом телефоне."
                    } else {
                        "Нужно установить или обновить Health Connect."
                    },
                    button = "Открыть Play Маркет",
                ) {
                    val uri = "market://details?id=${HealthRepository.PROVIDER_PACKAGE}&url=healthconnect%3A%2F%2Fonboarding".toUri()
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.vending"))
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }
                }
                state.status == HealthStatus.NeedsPermission -> SetupMessage(
                    text = "SoVa читает шаги, тренировки, калории и сон из Health Connect.\n\n" +
                        "Сначала включите синхронизацию с Health Connect в Mi Fitness, затем нажмите кнопку.\n\n" +
                        "В окне Health Connect включите «Разрешить все», затем нажмите «Разрешить» внизу." +
                        (state.error?.let { "\n\n⚠️ $it" } ?: ""),
                    button = "Подключить Health Connect",
                    onClick = requestPermissions,
                    secondaryButton = "Настройки Health Connect",
                    onSecondary = openHealthConnectSettings,
                )
                else -> {
                    val me = state.me
                    if (me == null) {
                        if (state.error != null) {
                            SetupMessage(
                                text = state.error!!,
                                button = "Повторить",
                                onClick = { viewModel.refresh(force = true) },
                                secondaryButton = "Настройки Health Connect",
                                onSecondary = openHealthConnectSettings,
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    } else {
                        Dashboard(
                            state, me, isMe = true,
                            onSetGoal = viewModel::setStepGoal,
                            onGrantMore = requestPermissions,
                            onOpenHistory = { historyFor = selectedUid },
                            onSyncMiFitness = openMiFitness,
                        )
                    }
                }
            }
            if (state.loading && state.me != null && isMe) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }

    historyFor?.let { uid ->
        val days = state.daysOf(uid)
        val goal = (if (uid == profiles.myUid) state.me?.stepGoal else state.partner?.stepGoal) ?: Gamification.DEFAULT_STEP_GOAL
        HistoryScreen(
            title = "История: спорт",
            selectedUid = uid,
            onSelectUid = { historyFor = it },
            metrics = activityMetrics(days, goal),
            dayDetail = { date -> DayDetail(days[date], date, goal) },
            onDismiss = { historyFor = null },
        )
    }
}

fun activityMetrics(days: Map<LocalDate, DayStats>, stepGoal: Int): List<HistoryMetric> = listOf(
    HistoryMetric("Шаги", "шагов", value = { days[it]?.steps?.toDouble() }, goal = { stepGoal.toDouble() }),
    HistoryMetric("Активные ккал", "ккал", value = { days[it]?.activeKcal?.toDouble() }),
    HistoryMetric(
        "Тренировки", "мин", value = { days[it]?.exerciseMinutes?.toDouble() },
        goal = { Gamification.EXERCISE_GOAL_MINUTES.toDouble() },
    ),
    HistoryMetric(
        "Сон", "ч", value = { days[it]?.sleep?.let { s -> s.asleepMinutes / 60.0 } },
        goal = { Gamification.GOOD_SLEEP_MINUTES / 60.0 }, showTotal = false, decimals = 1,
    ),
)

@Composable
private fun DayDetail(day: DayStats?, date: LocalDate, stepGoal: Int) {
    if (day == null) {
        Text("Нет данных за этот день.")
        return
    }
    SectionCard(if (Gamification.goalMet(day, stepGoal)) "Цель выполнена ✅" else "Цель не выполнена") {
        Text("${fmt(day.steps)} / ${fmt(stepGoal)} шагов", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatBox("🔥 ${day.activeKcal}", "активные ккал")
            StatBox("⏱️ ${day.exerciseMinutes}", "мин трен.")
            StatBox("+${Gamification.xpForDay(day, stepGoal)}", "XP")
        }
        if (day.totalKcal > 0) Text("Всего сожжено: ${fmt(day.totalKcal)} ккал", style = MaterialTheme.typography.bodySmall)
    }
    day.sleep?.let { SleepDetails(it) }
}

private const val MI_FITNESS_PACKAGE = "com.xiaomi.wearable"

@Composable
private fun MiFitnessSyncRow(state: ActivityUiState, onSync: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                state.waitingForMiFitness -> "Ждём данные из Mi Fitness…"
                state.updatedAt != null -> "Обновлено в ${state.updatedAt.format(DateTimeFormatter.ofPattern("HH:mm"))}"
                else -> ""
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onSync, enabled = !state.waitingForMiFitness) { Text("🔄 Обновить из Mi Fitness") }
    }
}

@Composable
private fun SetupMessage(
    text: String,
    button: String? = null,
    onClick: () -> Unit = {},
    secondaryButton: String? = null,
    onSecondary: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🏃", style = MaterialTheme.typography.displayMedium)
        Text(text, textAlign = TextAlign.Center)
        if (button != null) Button(onClick = onClick) { Text(button) }
        if (secondaryButton != null) TextButton(onClick = onSecondary) { Text(secondaryButton) }
    }
}

@Composable
private fun Dashboard(
    state: ActivityUiState,
    progress: MyProgress,
    isMe: Boolean,
    onSetGoal: (Int) -> Unit,
    onGrantMore: () -> Unit,
    onOpenHistory: () -> Unit,
    onSyncMiFitness: () -> Unit = {},
) {
    var editGoal by remember { mutableStateOf(false) }
    var showAchievements by remember { mutableStateOf(false) }
    val days = if (isMe) state.myDays else state.partnerDays

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isMe) state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (isMe && state.missingOptionalPermissions) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Разрешите калории, тренировки и сон, чтобы открыть всё.",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = onGrantMore) { Text("Разрешить") }
                }
            }
        }
        if (isMe) MiFitnessSyncRow(state, onSyncMiFitness)
        LevelCard(progress)
        TodayCard(progress, editable = isMe, onEditGoal = { editGoal = true })
        WeekPreviewCard("Шаги за неделю", activityMetrics(days, progress.stepGoal).first(), onOpenHistory)
        SleepCard(progress)
        StreaksCard(progress)
        CoupleCard(state)
        AchievementsCard(progress.achievements, onShowAll = { showAchievements = true })
    }

    if (editGoal) {
        StepGoalDialog(current = progress.stepGoal, onDismiss = { editGoal = false }) {
            onSetGoal(it)
            editGoal = false
        }
    }
    if (showAchievements) {
        AchievementsDialog("Достижения", progress.achievements, onDismiss = { showAchievements = false })
    }
}

@Composable
private fun LevelCard(me: MyProgress) {
    SectionCard("Уровень ${me.level} · ${me.levelTitle}") {
        LinearProgressIndicator(
            progress = { me.xpIntoLevel.toFloat() / me.xpLevelSpan },
            modifier = Modifier.fillMaxWidth().height(10.dp),
        )
        Text(
            "${me.xpIntoLevel} / ${me.xpLevelSpan} XP до уровня ${me.level + 1}  ·  всего ${fmt(me.xp)} XP",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun TodayCard(me: MyProgress, editable: Boolean, onEditGoal: () -> Unit) {
    SectionCard("Сегодня") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmt(me.today.steps), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                " / ${fmt(me.stepGoal)} шагов" + if (editable) " ✏️" else "",
                modifier = Modifier.let { if (editable) it.clickable(onClick = onEditGoal) else it }.padding(bottom = 4.dp),
            )
        }
        LinearProgressIndicator(
            progress = { (me.today.steps.toFloat() / me.stepGoal).coerceAtMost(1f) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatBox("🔥 ${me.today.activeKcal}", "активные ккал")
            StatBox("⏱️ ${me.today.exerciseMinutes}", "мин трен.")
            StatBox("+${Gamification.xpForDay(me.today, me.stepGoal)}", "XP сегодня")
        }
        Text(
            "Цель: ${fmt(me.stepGoal)} шагов или ${Gamification.EXERCISE_GOAL_MINUTES} мин тренировки" +
                if (me.today.totalKcal > 0) "  ·  всего сожжено ${fmt(me.today.totalKcal)} ккал" else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val DeepColor = Color(0xFF3F51B5)
private val RemColor = Color(0xFF9C27B0)
private val LightColor = Color(0xFF64B5F6)
private val AwakeColor = Color(0xFFFFB74D)

@Composable
private fun SleepCard(me: MyProgress) {
    val night = me.lastSleep
    if (night == null) {
        SectionCard("Сон 😴") {
            Text(
                "Нет данных о сне за прошлую ночь. Спите с браслетом и проверьте, что Mi Fitness передаёт сон в Health Connect.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    SleepDetails(night)
    if (me.sleepAvgMinutes != null) {
        Text(
            "В среднем за 7 дней: ${formatMinutes(me.sleepAvgMinutes)} · оценка ${me.sleepAvgScore}  ·  +${Gamification.SLEEP_BONUS_XP} XP за ночь от 7 ч",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun SleepDetails(night: SleepNight) {
    SectionCard("Сон 😴") {
        val time = DateTimeFormatter.ofPattern("HH:mm")
        val zone = ZoneId.systemDefault()
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatMinutes(night.asleepMinutes), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "  ·  оценка ${night.score} (${Gamification.sleepLabel(night.score)})",
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Text(
            "${night.start.atZone(zone).format(time)} → ${night.end.atZone(zone).format(time)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (night.hasStages) {
            val total = (night.deepMinutes + night.remMinutes + night.lightMinutes + night.awakeMinutes).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(14.dp)) {
                listOf(
                    night.deepMinutes to DeepColor, night.lightMinutes to LightColor,
                    night.remMinutes to RemColor, night.awakeMinutes to AwakeColor,
                ).filter { it.first > 0 }.forEach { (minutes, color) ->
                    Box(Modifier.weight(minutes.toFloat() / total).fillMaxHeight().background(color))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StageLabel("Глуб.", night.deepMinutes, DeepColor)
                StageLabel("Лёгк.", night.lightMinutes, LightColor)
                StageLabel("REM", night.remMinutes, RemColor)
                StageLabel("Пробужд.", night.awakeMinutes, AwakeColor)
            }
        }
    }
}

@Composable
private fun StageLabel(name: String, minutes: Long, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(8.dp).height(8.dp).background(color, RoundedCornerShape(2.dp)))
        Text(" $name ${minutes / 60}:${"%02d".format(minutes % 60)}", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StreaksCard(me: MyProgress) {
    SectionCard("Серии") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatBox("🔥 ${me.dailyStreak}", "дней подряд")
            StatBox("📅 ${me.weeklyStreak}", "недель подряд")
            StatBox("${me.weekGoalDays}/${Gamification.GOAL_DAYS_PER_WEEK}", "дней с целью")
        }
    }
}

@Composable
private fun CoupleCard(state: ActivityUiState) {
    val me = state.me ?: return
    val profiles = LocalProfiles.current
    SectionCard("Совместный челлендж 💑") {
        val teamProgress = state.teamWeekSteps.toFloat() / Gamification.TEAM_WEEKLY_STEP_GOAL
        Text("Общая цель недели: ${fmt(state.teamWeekSteps)} / ${fmt(Gamification.TEAM_WEEKLY_STEP_GOAL)} шагов")
        LinearProgressIndicator(progress = { teamProgress.coerceAtMost(1f) }, modifier = Modifier.fillMaxWidth())
        if (teamProgress >= 1f) Text("🎉 Общая цель достигнута!")

        data class Line(val uid: String, val level: Int, val weekSteps: Long, val streak: Int, val kcal: Int, val sleep: Long?)
        val rows = listOf(
            Line(state.myUid, me.level, me.weekSteps, me.dailyStreak, me.today.activeKcal,
                me.lastSleep?.takeIf { it.date == LocalDate.now() }?.asleepMinutes),
        ) + state.partners.map { Line(it.uid, it.level, it.weekSteps, it.dailyStreak, it.todayActiveKcal, it.sleepMinutes) }
        val leader = rows.maxByOrNull { it.weekSteps }?.uid
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(profiles.byUid[row.uid], size = 36.dp)
                Column(Modifier.padding(start = 10.dp)) {
                    Text(
                        (if (row.uid == leader && rows.size > 1) "👑 " else "") +
                            (if (row.uid == state.myUid) "Я" else profiles.nameOf(row.uid)) + " · ур. ${row.level}",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${fmt(row.weekSteps)} шагов за неделю · 🔥${row.streak} · ${row.kcal} ккал сегодня" +
                            (row.sleep?.let { " · 😴 ${formatMinutes(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (state.partners.isEmpty()) {
            Text(
                "Партнёр появится здесь, когда откроет вкладку «Спорт».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepGoalDialog(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    val value = text.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Цель по шагам") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(5) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                supportingText = { Text("1 000 – 50 000. XP пересчитается с новой целью.") },
            )
        },
        confirmButton = {
            TextButton(enabled = value != null && value in 1000..50_000, onClick = { onSave(value!!) }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
