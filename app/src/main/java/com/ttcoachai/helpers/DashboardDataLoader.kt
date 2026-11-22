package com.ttcoachai.helpers

import com.google.firebase.auth.FirebaseAuth
import com.ttcoachai.managers.CloudSyncManager
import com.ttcoachai.models.TrainingSession
import java.util.Calendar
import java.util.TimeZone

/**
 * Helper class to load dashboard data from cloud.
 * Provides last-session summary, this-week aggregation and streak/goal progress
 * for the gold-dark Home/Dashboard screen.
 */
class DashboardDataLoader(
    private val cloudSyncManager: CloudSyncManager,
    private val weeklyGoalProvider: () -> Int
) {

    /**
     * Loads dashboard data from cloud.
     * Returns null if user is not authenticated.
     */
    suspend fun loadDashboardData(): DashboardData? {
        if (!cloudSyncManager.isAuthenticated) {
            return null
        }

        return try {
            val sessions = cloudSyncManager.getRecentSessions(100)
            val progress = cloudSyncManager.getUserProgress()

            val user = FirebaseAuth.getInstance().currentUser
            val displayName = user?.displayName
            val greetingName = firstName(displayName)
            val avatarInitial = initial(displayName)
            val avatarPhotoUrl = user?.photoUrl?.toString()

            val lastSession = buildLastSession(sessions)
            val window = WeekWindow.of(System.currentTimeMillis())

            // Count from the same sessions/window the bars use; the cumulative
            // progress.weeklySessionsCount never resets, so it is not used.
            val weeklyGoal = DashboardGoal.normalize(weeklyGoalProvider())
            val weeklyDone = window.countInWeek(sessions)
            val weeklyProgressPct = if (weeklyGoal > 0) {
                ((weeklyDone * 100) / weeklyGoal).coerceIn(0, 100)
            } else 0

            DashboardData(
                greetingName = greetingName,
                avatarInitial = avatarInitial,
                avatarPhotoUrl = avatarPhotoUrl,
                lastSession = lastSession,
                weekBars = window.bars(sessions),
                todayDowIndex = window.todayDowIndex,
                streakDays = progress?.currentStreak ?: 0,
                weeklyDone = weeklyDone,
                weeklyGoal = weeklyGoal,
                weeklyProgressPct = weeklyProgressPct
            )
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to load dashboard data", e)
            null
        }
    }

    /** First word of the display name, or null if unavailable. Fallback handled in UI. */
    private fun firstName(displayName: String?): String? {
        val trimmed = displayName?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return trimmed.split(" ").firstOrNull { it.isNotBlank() } ?: trimmed
    }

    private fun initial(displayName: String?): String {
        val trimmed = displayName?.trim().orEmpty()
        val c = trimmed.firstOrNull { it.isLetterOrDigit() }
        return c?.uppercaseChar()?.toString() ?: "U"
    }

    private fun buildLastSession(sessions: List<TrainingSession>): LastSessionUi? {
        val last = sessions.maxByOrNull { it.startTime } ?: return null
        val strokes = last.strokeCount
        val accuracyPct = (last.accuracy * 100).toInt().coerceIn(0, 100)
        val consistencyPct = if (last.strokeCount > 0) {
            (last.correctStrokes * 100 / last.strokeCount).coerceIn(0, 100)
        } else 0

        return LastSessionUi(
            sessionId = last.id,
            exerciseName = last.exerciseName,
            startTime = last.startTime,
            strokes = strokes,
            accuracyPct = accuracyPct,
            consistencyPct = consistencyPct
        )
    }

    companion object {
        private const val TAG = "DashboardDataLoader"
    }
}

/**
 * Summary of the most recent training session for the Last Session card.
 */
data class LastSessionUi(
    val sessionId: String,
    val exerciseName: String,
    val startTime: Long,
    val strokes: Int,
    val accuracyPct: Int,
    val consistencyPct: Int
)

/**
 * Container for dashboard data (gold-dark Home screen).
 */
data class DashboardData(
    val greetingName: String?,
    val avatarInitial: String,
    val avatarPhotoUrl: String?,
    val lastSession: LastSessionUi?,
    val weekBars: List<Float>,
    val todayDowIndex: Int,
    val streakDays: Int,
    val weeklyDone: Int,
    val weeklyGoal: Int,
    val weeklyProgressPct: Int
)

/** Weekly goal sanity: at least 1 (avoids divide-by-zero / "0 sessions" goal). */
object DashboardGoal {
    fun normalize(goal: Int): Int = goal.coerceAtLeast(1)
}

/**
 * Monday-first week window containing [nowMs]. Pure; shared by the weekly count and bars.
 */
class WeekWindow private constructor(
    val start: Long,
    val end: Long,
    val todayDowIndex: Int,
    private val tz: TimeZone
) {
    fun contains(startTime: Long): Boolean = startTime in start until end

    fun countInWeek(sessions: List<TrainingSession>): Int = sessions.count { contains(it.startTime) }

    /**
     * 7 bars (Mon..Sun) scaled by busiest day's real stroke count. Presentation floor:
     * a day with >=1 session renders at least [MIN_VISIBLE_BAR]; no-session days stay 0.
     */
    fun bars(sessions: List<TrainingSession>): List<Float> {
        val perDay = IntArray(7)
        val hasSession = BooleanArray(7)
        sessions.forEach { s ->
            if (contains(s.startTime)) {
                val c = Calendar.getInstance(tz).apply { timeInMillis = s.startTime }
                val idx = mondayIndex(c.get(Calendar.DAY_OF_WEEK))
                perDay[idx] += s.strokeCount
                hasSession[idx] = true
            }
        }
        val max = perDay.maxOrNull() ?: 0
        return List(7) { i ->
            when {
                !hasSession[i] -> 0f
                max <= 0 -> MIN_VISIBLE_BAR
                else -> (perDay[i].toFloat() / max).coerceAtLeast(MIN_VISIBLE_BAR)
            }
        }
    }

    companion object {
        const val MIN_VISIBLE_BAR = 0.1f

        fun of(nowMs: Long, tz: TimeZone = TimeZone.getDefault()): WeekWindow {
            val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
            val todayDow = mondayIndex(cal.get(Calendar.DAY_OF_WEEK))
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.add(Calendar.DAY_OF_YEAR, -todayDow)
            val start = cal.timeInMillis
            cal.add(Calendar.DAY_OF_YEAR, 7)
            return WeekWindow(start, cal.timeInMillis, todayDow, tz)
        }

        /** Calendar.DAY_OF_WEEK (Sun=1..Sat=7) -> Monday-first index (Mon=0..Sun=6). */
        private fun mondayIndex(dayOfWeek: Int): Int = (dayOfWeek + 5) % 7
    }
}
