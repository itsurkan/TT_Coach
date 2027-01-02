package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.drill.movements.ForehandDrive
import com.ttcoachai.shared.io.PoseJsonV2Parser
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseSequence2D
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The big-swing `shoulder_turn` band on `video_3` (its owner's side view), as filmed and with the turn removed. */
class ShoulderTurnBandsFixtureTest {

    private val key = DrillMetrics.METRIC_SHOULDER_TURN
    private val bands = ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS

    private val video3 = PoseJsonV2Parser.parse(File("src/commonTest/resources/fixtures/video_3_rtm.json").readText())

    /**
     * Every frame keeps its shoulder midpoint but takes the shoulder offset of a finish: that of the first
     * stroke still running at that frame (the last stroke's after the end). So the shoulders never turn.
     */
    private fun withoutShoulderTurn(seq: PoseSequence2D): PoseSequence2D {
        val strokes = MovementRepPipeline(ForehandDrive.DEFINITION).detectReps(seq, Handedness.RIGHT)
        val offsets = strokes.map { stroke ->
            val finish = seq.frames[
                StrokeKeyFrames.finishFrame(stroke, seq.frames, Handedness.RIGHT, seq.aspectRatio, 0.3f)
            ].keypoints
            val ls = finish[Coco17.LEFT_SHOULDER]
            val rs = finish[Coco17.RIGHT_SHOULDER]
            (rs.x - ls.x) / 2 to (rs.y - ls.y) / 2
        }
        return seq.copy(frames = seq.frames.mapIndexed { index, frame ->
            if (frame.keypoints.isEmpty()) return@mapIndexed frame
            val stroke = strokes.indexOfFirst { index <= it.endFrame }.let { if (it < 0) strokes.lastIndex else it }
            val (dx, dy) = offsets[stroke]
            val ls = frame.keypoints[Coco17.LEFT_SHOULDER]
            val rs = frame.keypoints[Coco17.RIGHT_SHOULDER]
            val midX = (ls.x + rs.x) / 2
            val midY = (ls.y + rs.y) / 2
            frame.copy(keypoints = frame.keypoints.toMutableList().also {
                it[Coco17.LEFT_SHOULDER] = Keypoint2D(midX - dx, midY - dy, ls.score)
                it[Coco17.RIGHT_SHOULDER] = Keypoint2D(midX + dx, midY + dy, rs.score)
            })
        })
    }

    private fun replay(seq: PoseSequence2D, view: CameraView?): List<RepEvent> {
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands),
            aspectRatio = seq.aspectRatio,
            rules = emptyList(),
            handedness = Handedness.RIGHT,
            cameraYawDeg = null,
            metricBands = bands,
            postureSampling = PostureSampling.WHOLE_STROKE,
            viewProvider = view?.let { v -> { _: Float? -> v } }
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }
        for (f in seq.frames) session.onFrame(f.keypoints, f.timestampMs)
        return reps
    }

    private fun RepEvent.turnCues() = cues.filter { it.metricKey == key }

    @Test fun recordedStrokesGetNoShoulderTurnCue() {
        for (view in listOf(null, CameraView.SIDE)) {
            val reps = replay(video3, view).filter { it.placementOk }
            assertTrue(reps.count { key in it.metrics } >= 10, "$view measured: ${reps.map { it.metrics[key] }}")
            assertTrue(reps.all { it.turnCues().isEmpty() }, "$view: ${reps.map { it.metrics[key] }}")
        }
    }

    @Test fun strokesWithoutATurnAreCuedFromTheSide() {
        val still = withoutShoulderTurn(video3)
        for (view in listOf(null, CameraView.SIDE)) {
            val reps = replay(still, view).filter { it.placementOk && key in it.metrics }
            assertTrue(reps.size >= 10, "$view reps: ${reps.size}")
            for (rep in reps) {
                assertEquals(
                    listOf(CueDirection.TOO_LOW), rep.turnCues().map { it.direction },
                    "$view rep at ${rep.peakMs}: ${rep.metrics[key]}"
                )
            }
        }
    }

    @Test fun otherViewsNeverCueTheShoulderTurn() {
        for (seq in listOf(video3, withoutShoulderTurn(video3))) {
            for (view in listOf(CameraView.FRONT_45, CameraView.FRONT, CameraView.BEHIND)) {
                val reps = replay(seq, view)
                assertTrue(reps.isNotEmpty(), "$view")
                assertTrue(reps.all { it.turnCues().isEmpty() }, "$view")
            }
        }
    }
}
