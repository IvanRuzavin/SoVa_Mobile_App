package rs.sova.sova_app.activity

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.util.Date

/** Public summary of one player, stored in activity/{uid} so the partner can see it. */
data class PlayerStats(
    val uid: String,
    val name: String,
    val xp: Int,
    val level: Int,
    val todaySteps: Long,
    val weekSteps: Long,
    val dailyStreak: Int,
    val weeklyStreak: Int,
    val stepGoal: Int,
    val startDate: LocalDate?,
    val todayActiveKcal: Int,
    /** Last night's sleep, only if it was last night (null otherwise). */
    val sleepMinutes: Long?,
    val sleepScore: Int?,
    val updatedAt: Timestamp?,
)

data class ActivityProfile(val startDate: LocalDate?, val stepGoal: Int?, val daysBackfilled: Boolean)

/**
 * Firestore:
 *   activity/{uid}              summary (above) + startDate, stepGoal, daysBackfilled
 *   activity/{uid}/days/{date}  daily stats, so the partner can see full history and progress
 */
class ActivityRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private val players = db.collection("activity")

    suspend fun loadProfile(uid: String): ActivityProfile = try {
        val doc = players.document(uid).get().await()
        ActivityProfile(
            startDate = doc.getString("startDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            stepGoal = doc.getLong("stepGoal")?.toInt(),
            daysBackfilled = doc.getBoolean("daysBackfilled") == true,
        )
    } catch (e: Exception) {
        ActivityProfile(null, null, daysBackfilled = true) // offline: don't backfill now
    }

    fun publish(uid: String, data: Map<String, Any>) {
        players.document(uid).set(data + ("updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
    }

    /** Writes daily stats (in batches of 400) for the partner's view and history. */
    fun publishDays(uid: String, days: List<DayStats>) {
        val col = players.document(uid).collection("days")
        days.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { d -> batch.set(col.document(d.date.toString()), d.toMap()) }
            batch.commit()
        }
    }

    fun observeDays(uid: String): Flow<List<DayStats>> = callbackFlow {
        val registration = players.document(uid).collection("days").addSnapshotListener { snapshot, _ ->
            trySend(snapshot?.documents.orEmpty().mapNotNull { it.toDayStats() })
        }
        awaitClose { registration.remove() }
    }

    fun observePlayers(): Flow<List<PlayerStats>> = callbackFlow {
        val registration = players.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            trySend(snapshot?.documents.orEmpty().map { it.toPlayer() })
        }
        awaitClose { registration.remove() }
    }

    private fun DayStats.toMap(): Map<String, Any?> = mapOf(
        "steps" to steps,
        "exerciseMinutes" to exerciseMinutes,
        "activeKcal" to activeKcal,
        "totalKcal" to totalKcal,
        "sleepStart" to sleep?.let { Timestamp(Date.from(it.start)) },
        "sleepEnd" to sleep?.let { Timestamp(Date.from(it.end)) },
        "sleepAsleep" to sleep?.asleepMinutes,
        "sleepDeep" to sleep?.deepMinutes,
        "sleepRem" to sleep?.remMinutes,
        "sleepLight" to sleep?.lightMinutes,
        "sleepAwake" to sleep?.awakeMinutes,
        "sleepHasStages" to sleep?.hasStages,
    )

    private fun DocumentSnapshot.toDayStats(): DayStats? {
        val date = runCatching { LocalDate.parse(id) }.getOrNull() ?: return null
        val asleep = getLong("sleepAsleep")
        val start = getTimestamp("sleepStart")
        val end = getTimestamp("sleepEnd")
        return DayStats(
            date = date,
            steps = getLong("steps") ?: 0,
            exerciseMinutes = getLong("exerciseMinutes") ?: 0,
            activeKcal = getLong("activeKcal")?.toInt() ?: 0,
            totalKcal = getLong("totalKcal")?.toInt() ?: 0,
            sleep = if (asleep != null && start != null && end != null) SleepNight(
                date = date,
                start = start.toDate().toInstant(),
                end = end.toDate().toInstant(),
                asleepMinutes = asleep,
                deepMinutes = getLong("sleepDeep") ?: 0,
                remMinutes = getLong("sleepRem") ?: 0,
                lightMinutes = getLong("sleepLight") ?: 0,
                awakeMinutes = getLong("sleepAwake") ?: 0,
                hasStages = getBoolean("sleepHasStages") == true,
            ) else null,
        )
    }

    private fun DocumentSnapshot.toPlayer(): PlayerStats {
        val today = LocalDate.now()
        val weekStart = Gamification.weekStart(today)
        val isToday = getString("todayDate") == today.toString()
        val sleptToday = getString("lastSleepDate") == today.toString()
        return PlayerStats(
            uid = id,
            name = getString("name").orEmpty(),
            xp = getLong("xp")?.toInt() ?: 0,
            level = getLong("level")?.toInt() ?: 1,
            // Stale values from an earlier day/week count as zero.
            todaySteps = if (isToday) getLong("todaySteps") ?: 0 else 0,
            weekSteps = if (getString("weekStart") == weekStart.toString()) getLong("weekSteps") ?: 0 else 0,
            dailyStreak = getLong("dailyStreak")?.toInt() ?: 0,
            weeklyStreak = getLong("weeklyStreak")?.toInt() ?: 0,
            stepGoal = getLong("stepGoal")?.toInt() ?: Gamification.DEFAULT_STEP_GOAL,
            startDate = getString("startDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            todayActiveKcal = if (isToday) getLong("todayActiveKcal")?.toInt() ?: 0 else 0,
            sleepMinutes = if (sleptToday) getLong("lastSleepMinutes") else null,
            sleepScore = if (sleptToday) getLong("lastSleepScore")?.toInt() else null,
            updatedAt = getTimestamp("updatedAt"),
        )
    }
}
