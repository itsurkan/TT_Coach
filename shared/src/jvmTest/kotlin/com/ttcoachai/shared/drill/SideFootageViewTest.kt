package com.ttcoachai.shared.drill

import com.ttcoachai.shared.TestFixturesV2
import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.CameraViewEstimator
import com.ttcoachai.shared.drill.movements.ForehandDrive
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseSequence2D
import java.io.File
import com.ttcoachai.shared.io.PoseJsonV2Parser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Real footage filmed from the side must read SIDE on every stroke. */
class SideFootageViewTest {

    private fun video3() = PoseJsonV2Parser.parse(
        File("src/commonTest/resources/fixtures/video_3_rtm.json").readText()
    )

    private fun views(seq: PoseSequence2D): List<Pair<Long, CameraView?>> =
        MovementRepPipeline(ForehandDrive.DEFINITION).detectReps(seq, Handedness.RIGHT).map { stroke ->
            val angle = CameraViewEstimator.estimateForStroke(seq.frames, stroke, seq.aspectRatio, Handedness.RIGHT)
            seq.frames[stroke.peakFrame].timestampMs to angle?.let { CameraViewEstimator.classify(it) }
        }

    private fun assertAllSide(name: String, views: List<Pair<Long, CameraView?>>) {
        assertTrue(views.size >= 8, "$name strokes: ${views.size}")
        for ((peakMs, view) in views) assertEquals(CameraView.SIDE, view, "$name stroke at $peakMs")
    }

    @Test fun protocolClips() {
        assertAllSide("video_3", views(video3()))
        assertAllSide("video_4", views(TestFixturesV2.loadVideo4Rtm()))
    }

    @Test fun deviceSessions() {
        assertAllSide("run1", views(TestFixturesV2.smokeRun1SideMp()))
        assertAllSide("S2", views(TestFixturesV2.smokeBS2Mp()))
        // The first stroke of S1 comes while the player is still getting into position.
        assertAllSide("S1", views(TestFixturesV2.smokeBS1Mp()).drop(1))
    }

    /** run2 starts side-on; the camera is then turned about 45 degrees to the front. */
    @Test fun turnedCameraLeavesTheSideView() {
        val views = views(TestFixturesV2.smokeRun2Side45Mp()).drop(1) // walking into position
        val side = views.takeWhile { it.second == CameraView.SIDE }
        assertTrue(side.size >= 15, "side strokes: ${side.size}")
        assertTrue(views.drop(side.size).all { it.second != CameraView.SIDE }, "$views")
        assertTrue(views.size - side.size >= 5, "$views")
    }
}
