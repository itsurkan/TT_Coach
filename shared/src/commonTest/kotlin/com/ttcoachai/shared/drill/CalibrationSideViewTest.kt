package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.putHead
import com.ttcoachai.shared.analysis.putShoulders
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.PoseSequence2D
import com.ttcoachai.shared.models.Topology
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class CalibrationSideViewTest {

    private val wristXs = listOf(0.50f, 0.50f, 0.50f, 0.50f, 0.51f, 0.53f, 0.57f, 0.63f, 0.68f, 0.71f, 0.72f)

    /** Five strokes seen by a camera at [viewDeg]. */
    private fun sequence(viewDeg: Float): PoseSequence2D {
        val frames = List(5 * wristXs.size) { i ->
            val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
            putHead(kp, viewDeg)
            putShoulders(kp, viewDeg)
            kp[Coco17.LEFT_HIP] = Keypoint2D(0.49f, 0.55f, 1f)
            kp[Coco17.RIGHT_HIP] = Keypoint2D(0.51f, 0.55f, 1f)
            kp[Coco17.RIGHT_ELBOW] = Keypoint2D(0.50f, 0.42f, 1f)
            val stroke = i / wristXs.size
            kp[Coco17.RIGHT_WRIST] = Keypoint2D(wristXs[i % wristXs.size], 0.40f + stroke * 0.001f, 1f)
            kp[Coco17.RIGHT_KNEE] = Keypoint2D(0.46f, 0.72f, 1f)
            kp[Coco17.RIGHT_ANKLE] = Keypoint2D(0.48f, 0.90f, 1f)
            PoseFrame2D(i, i * 100L, kp)
        }
        return PoseSequence2D(
            topology = Topology.COCO17, model = "synthetic", videoName = "synthetic.mp4",
            intervalMs = 100L, totalFrames = frames.size, videoDurationMs = frames.size * 100L,
            videoWidth = 1000, videoHeight = 1000, frames = frames
        )
    }

    private fun calibrate(viewDeg: Float, requireSideView: Boolean, yaw: Float? = null) =
        DrillCalibrator.calibrate(
            sequence(viewDeg), "forehand_drive", 1L, minRepCount = 3,
            cameraYawDeg = yaw, requireSideView = requireSideView
        )

    @Test fun sideViewCalibrates() {
        assertEquals(calibrate(0f, requireSideView = false), calibrate(0f, requireSideView = true))
    }

    /** 20 deg off the side passes the 30 deg yaw gate but is not a side view. */
    @Test fun offSideIsRejectedOnlyWhenTheSideViewIsRequired() {
        for (angle in listOf(20f, -20f)) {
            calibrate(angle, requireSideView = false)
            assertFailsWith<DrillCalibrator.CameraPlacementException> { calibrate(angle, requireSideView = true) }
        }
    }

    @Test fun explicitYawSkipsTheHeadCheck() {
        calibrate(20f, requireSideView = true, yaw = 0f)
    }

    @Test fun checkedEntryPointReportsPlacement() {
        val outcome = DrillCalibrator.calibrateChecked(
            sequence(20f), "forehand_drive", 1L, minRepCount = 3, requireSideView = true
        )
        assertIs<CalibrationOutcome.PlacementError>(outcome)
    }

    @Test fun sideViewRefusalAsksForTheCameraAtTheSide() {
        val error = assertFailsWith<DrillCalibrator.CameraPlacementException> { calibrate(20f, requireSideView = true) }
        assertEquals(
            "Only 0 of 5 reps were filmed from the side (need 3) — put the camera at your side and " +
                "re-record calibration",
            error.message
        )
    }

    @Test fun yawRefusalNamesTheYawLimit() {
        val error = assertFailsWith<DrillCalibrator.CameraPlacementException> {
            calibrate(0f, requireSideView = true, yaw = 45f)
        }
        assertEquals(
            "Only 0 of 5 reps had the camera within 30° of the side view (need 3) — " +
                "reposition the camera and re-record calibration",
            error.message
        )
    }
}
