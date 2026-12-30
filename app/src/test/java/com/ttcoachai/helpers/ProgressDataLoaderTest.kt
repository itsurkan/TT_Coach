package com.ttcoachai.helpers

import com.ttcoachai.managers.CloudSyncManager
import com.ttcoachai.models.TrainingSession
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProgressDataLoaderTest {

    private val loader = ProgressDataLoader(mock(CloudSyncManager::class.java))

    private fun session(exerciseId: String, strokes: Int, accuracy: Float) = TrainingSession(
        id = "$exerciseId-$strokes", exerciseId = exerciseId, startTime = System.currentTimeMillis(),
        durationSeconds = 600, strokeCount = strokes, accuracy = accuracy
    )

    @Test
    fun skillsData_ignoresSessionsWithNoJudgedStroke() {
        val skills = loader.calculateSkillsData(
            listOf(session("forehand", 10, 0.8f), session("forehand", 0, 0f), session("service", 0, 0f))
        )
        assertEquals(mapOf("forehand" to 80), skills)
    }

    @Test
    fun weeklyChart_countsMinutesButNotAccuracyOfUnjudgedSession() {
        val data = loader.calculateWeeklyChartData(
            listOf(session("forehand", 10, 0.5f), session("forehand", 0, 0f))
        )
        assertEquals(20f, data.trainingMinutes.sum(), 0.001f)
        assertEquals(50f, data.accuracyPercentages.sum(), 0.001f)
    }
}
