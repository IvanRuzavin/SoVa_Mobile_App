package rs.sova.sova_app.activity

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.reflect.KClass

enum class HealthStatus { Unavailable, NeedsProviderUpdate, NeedsPermission, Ready }

/**
 * Reads data that Mi Fitness (or any other app) writes into Health Connect.
 * Steps are required; everything else is optional and only read when granted.
 */
class HealthRepository(private val context: Context) {

    private fun read(type: KClass<out Record>) = HealthPermission.getReadPermission(type)

    private val stepsPermission = read(StepsRecord::class)
    private val exercisePermission = read(ExerciseSessionRecord::class)
    private val activeKcalPermission = read(ActiveCaloriesBurnedRecord::class)
    private val totalKcalPermission = read(TotalCaloriesBurnedRecord::class)
    private val sleepPermission = read(SleepSessionRecord::class)

    val allPermissions: Set<String> = setOf(
        stepsPermission, exercisePermission, activeKcalPermission,
        totalKcalPermission, sleepPermission,
    )

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    private fun sdkAvailable() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    suspend fun grantedPermissions(): Set<String> =
        if (sdkAvailable()) client.permissionController.getGrantedPermissions() else emptySet()

    suspend fun status(): HealthStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_UNAVAILABLE -> HealthStatus.Unavailable
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthStatus.NeedsProviderUpdate
        else -> if (stepsPermission in grantedPermissions()) HealthStatus.Ready else HealthStatus.NeedsPermission
    }

    suspend fun missingPermissions(): Set<String> = allPermissions - grantedPermissions()

    /** Daily summaries [from]..[to] inclusive, in the phone's time zone. Sleep is assigned to the wake-up day. */
    suspend fun dailyStats(from: LocalDate, to: LocalDate): List<DayStats> {
        val granted = grantedPermissions()
        val metrics = buildSet<AggregateMetric<*>> {
            if (stepsPermission in granted) add(StepsRecord.COUNT_TOTAL)
            if (exercisePermission in granted) add(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)
            if (activeKcalPermission in granted) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
            if (totalKcalPermission in granted) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
        }
        Log.d(TAG, "aggregateGroupByPeriod $from..$to, ${metrics.size} metrics")
        val byDate = if (metrics.isEmpty()) emptyMap() else client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = metrics,
                timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                timeRangeSlicer = Period.ofDays(1),
            )
        ).associate { group ->
            val r = group.result
            group.startTime.toLocalDate() to DayStats(
                date = group.startTime.toLocalDate(),
                steps = r[StepsRecord.COUNT_TOTAL] ?: 0L,
                exerciseMinutes = r[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes() ?: 0L,
                activeKcal = r[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt() ?: 0,
                totalKcal = r[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.roundToInt() ?: 0,
            )
        }
        val sleep = if (sleepPermission in granted) sleepNights(from, to) else emptyMap()

        if (stepsPermission in granted) logRawStepsToday(to, byDate[to]?.steps ?: 0)

        // Every date gets an entry (zeros if no data), so streak logic sees every day.
        return generateSequence(from) { it.plusDays(1) }
            .takeWhile { !it.isAfter(to) }
            .map { date -> (byDate[date] ?: DayStats(date, 0, 0)).copy(sleep = sleep[date]) }
            .toList()
    }

    /**
     * Diagnostics: compares the aggregated step total with the raw step records and their source apps.
     * Raw records present but aggregate 0 = Health Connect's data-source priority excludes the app.
     */
    private suspend fun logRawStepsToday(today: LocalDate, aggregated: Long) {
        runCatching {
            val zone = ZoneId.systemDefault()
            val records = client.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(
                        today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant(),
                    ),
                    pageSize = 500,
                )
            ).records
            val bySource = records.groupBy { it.metadata.dataOrigin.packageName }
                .mapValues { (_, list) -> "${list.size} records / ${list.sumOf { it.count }} steps" }
            Log.d(TAG, "steps today: aggregated=$aggregated, raw=$bySource")
        }.onFailure { Log.w(TAG, "raw steps read failed", it) }
    }

    /** Active calories burned on [date], or null when Health Connect / the permission isn't available. */
    suspend fun activeCalories(date: LocalDate): Int? {
        if (activeKcalPermission !in grantedPermissions()) return null
        Log.d(TAG, "aggregate(activeCalories) $date")
        val result = client.aggregate(
            AggregateRequest(
                metrics = setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(date.atStartOfDay(), date.plusDays(1).atStartOfDay()),
            )
        )
        return result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt() ?: 0
    }

    private suspend fun sleepNights(from: LocalDate, to: LocalDate): Map<LocalDate, SleepNight> {
        val zone = ZoneId.systemDefault()
        val sessions = mutableListOf<SleepSessionRecord>()
        var pageToken: String? = null
        var pages = 0
        do {
            Log.d(TAG, "readRecords(sleep) page ${pages + 1}")
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(
                        from.minusDays(1).atStartOfDay(zone).toInstant(),
                        to.plusDays(1).atStartOfDay(zone).toInstant(),
                    ),
                    pageToken = pageToken,
                )
            )
            sessions += response.records
            // The Health Connect APK (Android 13 and lower) returns "" instead of null on the last page;
            // treating "" as "more pages" looped forever and burned the whole rate-limit quota.
            pageToken = response.pageToken?.takeIf { it.isNotEmpty() }
            pages++
        } while (pageToken != null && pages < MAX_PAGES)

        // The same night can be written by two apps (e.g. Mi Fitness and Google Fit):
        // keep the longest session and drop others that overlap it.
        val accepted = mutableListOf<SleepSessionRecord>()
        sessions.sortedByDescending { Duration.between(it.startTime, it.endTime) }.forEach { s ->
            if (accepted.none { it.startTime < s.endTime && s.startTime < it.endTime }) accepted += s
        }

        return accepted
            .groupBy { it.endTime.atZone(zone).toLocalDate() }
            .filterKeys { !it.isBefore(from) && !it.isAfter(to) }
            .mapValues { (date, nightSessions) -> toSleepNight(date, nightSessions) }
    }

    private fun toSleepNight(date: LocalDate, sessions: List<SleepSessionRecord>): SleepNight {
        var deep = 0L
        var rem = 0L
        var light = 0L
        var awake = 0L
        var otherAsleep = 0L
        var total = 0L
        sessions.forEach { s ->
            total += Duration.between(s.startTime, s.endTime).toMinutes()
            s.stages.forEach { stage ->
                val minutes = Duration.between(stage.startTime, stage.endTime).toMinutes()
                when (stage.stage) {
                    SleepSessionRecord.STAGE_TYPE_DEEP -> deep += minutes
                    SleepSessionRecord.STAGE_TYPE_REM -> rem += minutes
                    SleepSessionRecord.STAGE_TYPE_LIGHT -> light += minutes
                    SleepSessionRecord.STAGE_TYPE_AWAKE,
                    SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                    SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> awake += minutes
                    else -> otherAsleep += minutes
                }
            }
        }
        val hasStages = deep + rem + light > 0
        val asleep = if (sessions.any { it.stages.isNotEmpty() }) deep + rem + light + otherAsleep else total
        return SleepNight(
            date = date,
            start = sessions.minOf { it.startTime },
            end = sessions.maxOf { it.endTime },
            asleepMinutes = asleep,
            deepMinutes = deep,
            remMinutes = rem,
            lightMinutes = light,
            awakeMinutes = awake,
            hasStages = hasStages,
        )
    }

    companion object {
        private const val TAG = "SoVaHealth"
        private const val MAX_PAGES = 20
        const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
    }
}
