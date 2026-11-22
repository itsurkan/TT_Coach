package com.ttcoachai.shared.drill

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class CameraPlacementMonitorSyntheticTest {

    /** Torso length 0.3 (aspect 1); shoulder separation = sepFrac * 0.9 * 0.3. */
    private fun skeleton(shoulderSepX: Float): List<Keypoint2D> {
        val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 0.9f) }
        kp[Coco17.LEFT_SHOULDER] = Keypoint2D(0.5f - shoulderSepX / 2, 0.3f, 0.9f)
        kp[Coco17.RIGHT_SHOULDER] = Keypoint2D(0.5f + shoulderSepX / 2, 0.3f, 0.9f)
        kp[Coco17.LEFT_HIP] = Keypoint2D(0.5f, 0.6f, 0.9f)
        kp[Coco17.RIGHT_HIP] = Keypoint2D(0.5f, 0.6f, 0.9f)
        return kp
    }

    private val profile = skeleton(0.01f)   // ~2°
    private val frontal = skeleton(0.27f)   // 90°

    private fun feed(m: CameraPlacementMonitor, kp: List<Keypoint2D>, n: Int, startTs: Long = 0, dt: Long = 40): PlacementState {
        var s = PlacementState.UNKNOWN
        for (i in 0 until n) s = m.onFrame(kp, startTs + i * dt)
        return s
    }

    @Test fun profileBecomesSideOnAfterMinFrames() {
        val m = CameraPlacementMonitor(1f)
        // 40 ms spacing: 37 frames span 1440 ms (< 1500) -> not ready; 3 more cross it.
        assertEquals(PlacementState.UNKNOWN, feed(m, profile, 37))
        assertEquals(PlacementState.SIDE_ON, feed(m, profile, 3, startTs = 37 * 40))
        assertNotNull(m.lastP20Deg)
    }

    @Test fun frontalBecomesNotSideOn() {
        val m = CameraPlacementMonitor(1f)
        assertEquals(PlacementState.NOT_SIDE_ON, feed(m, frontal, 40))
    }

    @Test fun fewerThanMinValidFramesIsUnknown() {
        val m = CameraPlacementMonitor(1f)
        assertEquals(PlacementState.UNKNOWN, feed(m, frontal, 10))
        // low-score frames are dropped, do not count
        val bad = frontal.map { it.copy(score = 0.1f) }
        assertEquals(PlacementState.UNKNOWN, feed(m, bad, 40, startTs = 1000))
    }

    @Test fun unknownWhenWindowDrainsOfValidFrames() {
        val m = CameraPlacementMonitor(1f)
        feed(m, profile, 30)
        val bad = profile.map { it.copy(score = 0.1f) }
        assertEquals(PlacementState.UNKNOWN, feed(m, bad, 100, startTs = 2000))
    }

    @Test fun hysteresisDoesNotFlipBetween15And20() {
        // sin(deg)*0.27 = sep; 17.5 deg -> 0.0812
        val mid = skeleton(0.0812f)
        val m = CameraPlacementMonitor(1f)
        // first verdict from UNKNOWN with p20 in [15,20] -> SIDE_ON
        assertEquals(PlacementState.SIDE_ON, feed(m, mid, 40))
        // (timestamps are contiguous: a gap would drain the window to UNKNOWN and reset hysteresis)
        // stays SIDE_ON at 17.5 (<=20)
        assertEquals(PlacementState.SIDE_ON, feed(m, mid, 100, startTs = 2000))
        // goes NOT_SIDE_ON above 20
        assertEquals(PlacementState.NOT_SIDE_ON, feed(m, frontal, 100, startTs = 4000))
        // returning to 17.5 (>15) does NOT flip back
        assertEquals(PlacementState.NOT_SIDE_ON, feed(m, mid, 100, startTs = 8000))
        // dropping below 15 does
        assertEquals(PlacementState.SIDE_ON, feed(m, profile, 100, startTs = 12000))
    }

    @Test fun resetClearsState() {
        val m = CameraPlacementMonitor(1f)
        feed(m, frontal, 30)
        m.reset()
        assertEquals(PlacementState.UNKNOWN, m.state)
        assertEquals(null, m.lastP20Deg)
    }
}
