package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.frameIntervalMs
import com.ttcoachai.shared.analysis.BaselineDeriver
import com.ttcoachai.shared.analysis.CameraAngleEstimator
import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.CameraViewEstimator
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PersonalBaseline
import com.ttcoachai.shared.models.PoseSequence2D
import com.ttcoachai.shared.models.Stroke2D
import com.ttcoachai.shared.models.ViewGeometry
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Generic 2D pivot calibration (docs/superpowers/specs/
 * 2026-07-02-generic-movement-pipeline-design.md): detect reps in a calibration
 * recording for the given [definition], extract per-rep metrics at each detected
 * peak, and derive a PersonalBaseline via the 003 path (BaselineDeriver — design
 * decision 2: calibrate, don't re-teach). [DrillCalibrator.calibrate] is now a thin
 * delegating wrapper around this object with [com.ttcoachai.shared.drill.movements.ForehandDrive.DEFINITION].
 *
 * Pipeline: [MovementRepPipeline] (detect → ForwardStrokeFilter → RepFilter →
 * locomotion gate, per [definition]'s [RepValidationConfig]) → per-rep yaw gate →
 * per-rep metrics → deriveFromMetrics.
 *
 * Camera yaw is resolved PER REP (the player moves their feet): [cameraYawDeg]
 * override if given, else CameraAngleEstimator.estimateYawForStroke. Reps beyond
 * [maxCameraYawDeg] — or whose yaw is UNMEASURABLE (estimator returned null: no
 * scored shoulders+hips in the pre-stroke or stroke window; an unverifiable rep
 * must not enter a baseline) — are excluded; [DrillCalibrator.CameraPlacementException]
 * fires only when placement exclusions are what drops the count below [minRepCount]
 * (if even the unfiltered stroke count was short, deriveFromMetrics reports
 * "Insufficient valid reps" instead) — a baseline built from a badly placed camera
 * would poison every later feedback session.
 *
 * With `requireSideView`, a rep without a yaw override also needs a camera angle consistent with the
 * side view ([CameraViewEstimator], signed shoulders); the unsigned yaw estimate alone accepts some
 * 45 degree and rear views.
 */
object MovementCalibrator {

    fun calibrate(
        sequence: PoseSequence2D,
        definition: MovementDefinition,
        createdAtMs: Long,
        handedness: Handedness = Handedness.RIGHT,
        minRepCount: Int = 10,
        outlierSigmaThreshold: Double = 2.0,
        pipeline: MovementRepPipeline = MovementRepPipeline(definition),
        /** Explicit camera-yaw override applied to all reps; null → per-rep auto-estimate. */
        cameraYawDeg: Float? = null,
        maxCameraYawDeg: Float = DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG,
        /** Also check the camera side (ignored with a [cameraYawDeg] override). */
        requireSideView: Boolean = false
    ): PersonalBaseline {
        require(maxCameraYawDeg <= ViewGeometry.MAX_YAW_DEG) {
            "maxCameraYawDeg must be <= ViewGeometry.MAX_YAW_DEG (${ViewGeometry.MAX_YAW_DEG}°), " +
                "got $maxCameraYawDeg — the 1/cos xScale correction is undefined beyond it"
        }
        // Detection on plain aspect: peak finding tolerates uncorrected ≤30° yaw
        // (≤15% speed-magnitude error); metrics below use per-rep corrected xScale.
        val strokes = pipeline.detectReps(sequence, handedness)

        val strokesWithYaw = strokes.map { stroke ->
            stroke to (cameraYawDeg
                ?: CameraAngleEstimator.estimateYawForStroke(
                    sequence.frames, stroke, sequence.aspectRatio, sequence.frameIntervalMs
                ))
        }
        // Null yaw = placement unverifiable → excluded exactly like over-yaw
        // (conservatism: an unverifiable rep must not enter a baseline).
        fun isSideView(stroke: Stroke2D): Boolean {
            val angle = CameraViewEstimator.estimateForStroke(
                sequence.frames, stroke, sequence.aspectRatio, handedness
            )
            return angle != null && CameraViewEstimator.isConsistent(angle, CameraView.SIDE)
        }
        val checkView = requireSideView && cameraYawDeg == null
        val placed = strokesWithYaw.mapNotNull { (stroke, yaw) ->
            if (yaw != null && abs(yaw) <= maxCameraYawDeg && (!checkView || isSideView(stroke))) {
                stroke to yaw
            } else null
        }
        if (placed.size < minRepCount && placed.size < strokes.size && strokes.size >= minRepCount) {
            val count = "Only ${placed.size} of ${strokes.size} reps"
            throw DrillCalibrator.CameraPlacementException(
                if (checkView) {
                    "$count were filmed from the side (need $minRepCount) — " +
                        "put the camera at your side and re-record calibration"
                } else {
                    "$count had the camera within ${maxCameraYawDeg.roundToInt()}° of the side view " +
                        "(need $minRepCount) — reposition the camera and re-record calibration"
                }
            )
        }

        val repMetrics = placed.map { (stroke, yaw) ->
            val view = ViewGeometry(sequence.aspectRatio, yaw)
            StrokeMetrics.compute(sequence.frames, stroke, handedness, view.xScale, sequence.frameIntervalMs)
        }
        val repPhases = placed.map { (stroke, _) ->
            mapOf(
                // Backswing segmentation is deferred (needs direction-reversal analysis);
                // forward-swing and total cover the rhythm rules for v1.
                BaselineDeriver.PHASE_FORWARD_SWING_MS to
                    (stroke.peakFrame - stroke.startFrame) * sequence.frameIntervalMs.toDouble(),
                BaselineDeriver.PHASE_STROKE_TOTAL_MS to
                    (stroke.endFrame - stroke.startFrame) * sequence.frameIntervalMs.toDouble()
            )
        }
        return BaselineDeriver.deriveFromMetrics(
            repMetrics = repMetrics,
            repPhaseDurations = repPhases,
            drillType = definition.id,
            createdAtMs = createdAtMs,
            drillerHandedness = handedness.baselineString,
            minRepCount = minRepCount,
            outlierSigmaThreshold = outlierSigmaThreshold
        )
    }
}
