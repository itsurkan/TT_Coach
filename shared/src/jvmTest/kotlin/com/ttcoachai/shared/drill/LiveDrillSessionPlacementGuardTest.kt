package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveDrillSessionPlacementGuardTest {
    private fun run(provider: () -> Boolean): Pair<List<RepEvent>, Int> {
        val seq = TestFixturesV2.smokeRun1SideMp()
        val session = LiveDrillSession(
            baseline = ShippedBaselines.FOREHAND_ANDRII,
            aspectRatio = seq.videoWidth.toFloat() / seq.videoHeight,
            rules = emptyList(),
            cameraYawDeg = 0f,
            metricBands = ShippedBaselines.defaultBands(),
            placementProvider = provider
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        var spoken = 0
        for (f in seq.frames) spoken += session.onFrame(f.keypoints, f.timestampMs).size
        return reps to spoken
    }

    @Test fun providerFalseMarksRepsExcludedAndSilent() {
        val (reps, spoken) = run { false }
        assertTrue(reps.isNotEmpty())
        assertTrue(reps.all { !it.placementOk && it.cueCount == 0 && it.cues.isEmpty() })
        assertEquals(0, spoken)
    }

    @Test fun providerTrueKeepsDefaultBehaviour() {
        val (reps, _) = run { true }
        assertTrue(reps.any { it.placementOk })
    }
}
