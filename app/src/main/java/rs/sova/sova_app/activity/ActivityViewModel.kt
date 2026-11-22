package rs.sova.sova_app.activity

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import rs.sova.sova_app.auth.AuthRepository
import rs.sova.sova_app.auth.shortName
import java.time.LocalDate

/** Progress of one person, computed from their daily stats. */
data class MyProgress(
    val xp: Int,
    val level: Int,
    val levelTitle: String,
    val xpIntoLevel: Int,
    val xpLevelSpan: Int,
    val today: DayStats,
    val last7Days: List<DayStats>,
    val weekSteps: Long,
    val dailyStreak: Int,
    val weeklyStreak: Int,
    val weekGoalDays: Int,
    val stepGoal: Int,
    /** Most recent night in the last 2 days, if any. */
    val lastSleep: SleepNight?,
    val sleepAvgMinutes: Long?,
    val sleepAvgScore: Int?,
    val achievements: List<Achievement>,
)

data class ActivityUiState(
    val status: HealthStatus? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val myUid: String = "",
    val me: MyProgress? = null,
    val myDays: Map<LocalDate, DayStats> = emptyMap(),
    /** Optional Health Connect permissions (calories, sleep, workouts) not granted yet. */
    val missingOptionalPermissions: Boolean = false,
    val partners: List<PlayerStats> = emptyList(),
    val partnerProgress: MyProgress? = null,
    val partnerDays: Map<LocalDate, DayStats> = emptyMap(),
    /** When my data was last read successfully from Health Connect. */
    val updatedAt: java.time.LocalTime? = null,
    /** True right after returning from Mi Fitness while it may still be writing to Health Connect. */
    val waitingForMiFitness: Boolean = false,
) {
    val teamWeekSteps: Long get() = (me?.weekSteps ?: 0) + partners.sumOf { it.weekSteps }
    val partner: PlayerStats? get() = partners.firstOrNull()
    fun progressOf(uid: String): MyProgress? = if (uid == myUid) me else partnerProgress
    fun daysOf(uid: String): Map<LocalDate, DayStats> = if (uid == myUid) myDays else partnerDays
}

private const val HEALTH_TIMEOUT_MS = 20_000L
private const val MIN_REFRESH_INTERVAL_MS = 60_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityViewModel(application: Application) : AndroidViewModel(application) {
    private val health = HealthRepository(application)
    private val repository = ActivityRepository()
    private val auth = AuthRepository()

    val healthPermissions: Set<String> get() = health.allPermissions

    private val local = MutableStateFlow(ActivityUiState(myUid = auth.currentUser?.uid.orEmpty()))
    private var refreshJob: Job? = null
    private var lastSuccessAt = 0L

    private val players = repository.observePlayers().onStart { emit(emptyList()) }.catch { emit(emptyList()) }

    private val partnerDaysFlow = players
        .map { list -> list.firstOrNull { it.uid != auth.currentUser?.uid }?.uid }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) flowOf(emptyList()) else repository.observeDays(uid).catch { emit(emptyList()) }
        }

    val uiState: StateFlow<ActivityUiState> = combine(local, players, partnerDaysFlow) { state, all, days ->
        val partner = all.firstOrNull { it.uid != state.myUid }
        val partnerDays = days.associateBy { it.date }
        state.copy(
            partners = all.filter { it.uid != state.myUid },
            partnerDays = partnerDays,
            partnerProgress = partner?.let {
                if (days.isEmpty()) null
                else computeProgress(days.filter { d -> it.startDate == null || !d.date.isBefore(it.startDate) }, LocalDate.now(), it.stepGoal)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivityUiState())

    private var miFitnessOpenedAt = 0L

    /** The user tapped «Обновить из Mi Fitness» and is about to leave for Mi Fitness. */
    fun onMiFitnessOpened() {
        miFitnessOpenedAt = System.currentTimeMillis()
    }

    /**
     * Screen resumed. Coming back from Mi Fitness: read right away, then again after a short delay,
     * because Mi Fitness keeps writing to Health Connect for a few seconds after syncing with the band.
     */
    fun onResumed() {
        if (miFitnessOpenedAt == 0L) {
            refresh()
            return
        }
        miFitnessOpenedAt = 0L
        local.value = local.value.copy(waitingForMiFitness = true)
        refresh(force = true)
        viewModelScope.launch {
            kotlinx.coroutines.delay(15_000)
            refresh(force = true)
            refreshJob?.join()
            local.value = local.value.copy(waitingForMiFitness = false)
        }
    }

    /**
     * Re-reads Health Connect. [force] cancels a refresh that is still running (e.g. one that hung
     * before permissions were granted). Every Health Connect call is bounded by a timeout, because
     * some phones (OnePlus/Oppo) freeze the Health Connect app and calls then never return.
     */
    fun refresh(force: Boolean = false) {
        if (refreshJob?.isActive == true) {
            if (!force) return
            refreshJob?.cancel()
        }
        // Health Connect rate-limits apps; automatic refreshes (tab/app resume) run at most once a minute.
        if (!force && System.currentTimeMillis() - lastSuccessAt < MIN_REFRESH_INTERVAL_MS) return
        refreshJob = viewModelScope.launch {
            val user = auth.currentUser ?: return@launch
            local.value = local.value.copy(loading = true, error = null, myUid = user.uid)
            try {
                withTimeout(HEALTH_TIMEOUT_MS) { refreshInternal(user) }
            } catch (e: TimeoutCancellationException) {
                local.value = local.value.copy(
                    loading = false,
                    error = "Health Connect не отвечает. Вероятно, телефон ограничил его работу в фоне — " +
                        "разрешите Health Connect работать в фоне в настройках батареи и повторите.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.localizedMessage.orEmpty()
                local.value = local.value.copy(
                    loading = false,
                    error = if (message.contains("rate limit", ignoreCase = true) || message.contains("quota", ignoreCase = true)) {
                        "Health Connect временно ограничил число запросов. Подождите пару минут и нажмите «Повторить»."
                    } else {
                        message.ifEmpty { "Не удалось прочитать Health Connect" }
                    },
                )
            }
        }
    }

    private suspend fun refreshInternal(user: com.google.firebase.auth.FirebaseUser) {
            run {
                val status = health.status()
                if (status != HealthStatus.Ready) {
                    local.value = local.value.copy(status = status, loading = false)
                    return
                }
                // Connected: leave the setup screen right away, data follows.
                local.value = local.value.copy(status = status)
                val profile = repository.loadProfile(user.uid)
                val today = LocalDate.now()
                // First sync: count the last week too, so there's something to start with.
                val startDate = profile.startDate ?: today.minusDays(6)
                val stepGoal = profile.stepGoal ?: Gamification.DEFAULT_STEP_GOAL
                val days = health.dailyStats(startDate, today)
                val progress = computeProgress(days, today, stepGoal)

                lastSuccessAt = System.currentTimeMillis()
                local.value = local.value.copy(
                    updatedAt = java.time.LocalTime.now(),
                    status = status,
                    loading = false,
                    me = progress,
                    myDays = days.associateBy { it.date },
                    missingOptionalPermissions = health.missingPermissions().isNotEmpty(),
                )
                // Partner view/history: everything once, afterwards only the last few days (they still change).
                repository.publishDays(user.uid, if (profile.daysBackfilled) days.takeLast(3) else days)
                val sleep = progress.lastSleep
                repository.publish(
                    user.uid,
                    buildMap {
                        put("name", user.shortName())
                        put("startDate", startDate.toString())
                        put("stepGoal", stepGoal)
                        put("daysBackfilled", true)
                        put("xp", progress.xp)
                        put("level", progress.level)
                        put("todayDate", today.toString())
                        put("todaySteps", progress.today.steps)
                        put("todayActiveKcal", progress.today.activeKcal)
                        put("weekStart", Gamification.weekStart(today).toString())
                        put("weekSteps", progress.weekSteps)
                        put("dailyStreak", progress.dailyStreak)
                        put("weeklyStreak", progress.weeklyStreak)
                        if (sleep != null) {
                            put("lastSleepDate", sleep.date.toString())
                            put("lastSleepMinutes", sleep.asleepMinutes)
                            put("lastSleepScore", sleep.score)
                        }
                    },
                )
            }
    }

    fun setStepGoal(goal: Int) {
        val uid = auth.currentUser?.uid ?: return
        repository.publish(uid, mapOf("stepGoal" to goal.coerceIn(1000, 50_000)))
        // Firestore overlays pending local writes on reads, so refresh() already sees the new goal.
        refresh(force = true)
    }

    private fun computeProgress(days: List<DayStats>, today: LocalDate, stepGoal: Int): MyProgress {
        val byDate = days.associateBy { it.date }
        val xp = days.sumOf { Gamification.xpForDay(it, stepGoal) }
        val level = Gamification.levelFor(xp)
        val levelStart = Gamification.totalXpForLevel(level)
        val weekStart = Gamification.weekStart(today)
        val thisWeek = days.filter { !it.date.isBefore(weekStart) }
        val last7 = (6L downTo 0L).map { today.minusDays(it) }.map { byDate[it] ?: DayStats(it, 0, 0) }
        val recentNights = last7.mapNotNull { it.sleep }
        return MyProgress(
            xp = xp,
            level = level,
            levelTitle = Gamification.levelTitle(level),
            xpIntoLevel = xp - levelStart,
            xpLevelSpan = Gamification.totalXpForLevel(level + 1) - levelStart,
            today = byDate[today] ?: DayStats(today, 0, 0),
            last7Days = last7,
            weekSteps = thisWeek.sumOf { it.steps },
            dailyStreak = Gamification.dailyStreak(byDate, today, stepGoal),
            weeklyStreak = Gamification.weeklyStreak(byDate, today, stepGoal),
            weekGoalDays = thisWeek.count { Gamification.goalMet(it, stepGoal) },
            stepGoal = stepGoal,
            lastSleep = byDate[today]?.sleep ?: byDate[today.minusDays(1)]?.sleep,
            sleepAvgMinutes = recentNights.takeIf { it.isNotEmpty() }?.map { it.asleepMinutes }?.average()?.toLong(),
            sleepAvgScore = recentNights.takeIf { it.isNotEmpty() }?.map { it.score }?.average()?.toInt(),
            achievements = Gamification.achievements(days, stepGoal, level, xp),
        )
    }
}
