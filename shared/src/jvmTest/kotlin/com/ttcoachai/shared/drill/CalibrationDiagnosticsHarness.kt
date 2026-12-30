package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.frameIntervalMs
import com.ttcoachai.shared.analysis.BaselineDeriver
import com.ttcoachai.shared.analysis.CameraAngleEstimator
import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.CameraViewEstimator
import com.ttcoachai.shared.detection.StrokeDetector2D
import com.ttcoachai.shared.io.PoseJsonV2Parser
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.MetricStats
import com.ttcoachai.shared.models.PoseSequence2D
import com.ttcoachai.shared.models.Stroke2D
import com.ttcoachai.shared.models.ViewGeometry
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Reusable JVM diagnostic harness: runs ANY schema-v2 pose JSON through the SAME
 * calibration path `LiveCalibrationActivity` uses (`DrillCalibrator.calibrateChecked`,
 * minRepCount=10, handedness RIGHT, cameraYawDeg=null i.e. per-rep auto-estimate,
 * requireSideView=true; a `ttc.calib.yaw` override turns the side-view check off) and
 * prints WHY reps are dropped at every pipeline stage — detect -> ForwardStrokeFilter
 * -> RepFilter -> LocomotionFilter -> yaw gate + side-view check -> BaselineDeriver's 2-sigma outlier
 * exclusion -> final calibrateChecked outcome.
 *
 * Not a regression test: it takes no fixture of its own and asserts nothing beyond
 * "didn't crash". Point it at a clip via `-Pttc.calib.json=<path>` (see shared/build.gradle.kts,
 * which forwards `ttc.calib.json`/`ttc.calib.minReps`/`ttc.calib.yaw` Gradle properties as JVM
 * system properties). With the property absent (normal CI/local runs) this test prints one
 * line and returns — always green.
 *
 * Modeled closely on [ShippedBaselineDerivationHarness] — same "replicate the pipeline with
 * PUBLIC apis only" approach — but generalized to any input file and stage-by-stage instead
 * of a one-time editorial derivation for a single pinned fixture.
 *
 * Run: `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.CalibrationDiagnosticsHarness" \
 *   -Pttc.calib.json=Videos/andrii_1/andrii_1_poses_mediapipe_lite.json`
 */
class CalibrationDiagnosticsHarness {

    @Test
    fun printCalibrationDiagnostics() {
        val jsonPathProp = System.getProperty("ttc.calib.json")
        if (jsonPathProp.isNullOrBlank()) {
            println(
                "CalibrationDiagnosticsHarness: skipped — pass -Pttc.calib.json=<path to schema-v2 " +
                    "pose JSON> (e.g. Videos/andrii_1/andrii_1_poses_mediapipe_lite.json) to run diagnostics."
            )
            return
        }

        val minRepCount = System.getProperty("ttc.calib.minReps")?.toIntOrNull() ?: 10
        val yawOverride = System.getProperty("ttc.calib.yaw")?.toFloatOrNull()

        // Gradle's jvmTest working directory is the `shared/` module dir, so `../` reaches
        // the repo root (same trick as ShippedBaselineDerivationHarness). Accept an absolute
        // path unchanged.
        val rawFile = File(jsonPathProp)
        val file = if (rawFile.isAbsolute) rawFile else File("../$jsonPathProp")
        require(file.exists()) {
            "Missing ${file.path} (absolute: ${file.absolutePath}, cwd: ${File(".").absolutePath}) " +
                "— pass -Pttc.calib.json=<path relative to repo root, or absolute>"
        }

        val seq = PoseJsonV2Parser.parse(file.readText())
        val handedness = Handedness.RIGHT
        val requireSideView = yawOverride == null

        printHeader(seq)

        // === Stage-by-stage pipeline, mirroring DrillCalibrator.calibrate() /
        // MovementCalibrator.calibrate() with PUBLIC apis only ===
        val detected = StrokeDetector2D().detect(seq.frames, handedness, seq.aspectRatio, seq.frameIntervalMs)
        val forward = ForwardStrokeFilter.filter(detected, seq.frames, handedness)
        val banded = RepFilter.filter(forward)
        val stationary = LocomotionFilter.filterStationary(banded, seq.frames, seq.aspectRatio)

        println()
        println("=== Stage counts ===")
        println("detected (raw StrokeDetector2D)      = ${detected.size}")
        println("forward  (ForwardStrokeFilter)        = ${forward.size}")
        println("banded   (RepFilter)                  = ${banded.size}")
        println("stationary (LocomotionFilter)         = ${stationary.size}")

        printDroppedPeaks("ForwardStrokeFilter dropped", detected, forward)
        printDroppedPeaks("RepFilter dropped", forward, banded)
        printDroppedPeaks("LocomotionFilter dropped", banded, stationary)

        // === Per-rep yaw + metrics for the stage-survivor reps ===
        println()
        println("=== Per-rep yaw + metrics (stationary reps) ===")
        data class RepInfo(
            val index: Int,
            val stroke: Stroke2D,
            val yawEstimated: Float?,
            val yawUsed: Float,
            val passesYawGate: Boolean,
            val passesSideCheck: Boolean,
            val metrics: Map<String, Double>,
            val phases: Map<String, Double>
        )

        val repInfos = stationary.mapIndexed { index, stroke ->
            val yawEstimated = CameraAngleEstimator.estimateYawForStroke(
                seq.frames, stroke, seq.aspectRatio, seq.frameIntervalMs
            )
            val yawUsed = yawOverride ?: yawEstimated ?: 0f
            val usedFallbackZero = yawOverride == null && yawEstimated == null
            val passesYawGate = (yawOverride ?: yawEstimated)?.let {
                abs(it) <= DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG
            } ?: false

            val cameraAngle = CameraViewEstimator.estimateForStroke(
                seq.frames, stroke, seq.aspectRatio, handedness
            )
            val passesSideCheck = cameraAngle != null &&
                CameraViewEstimator.isConsistent(cameraAngle, CameraView.SIDE)

            // CameraAngleEstimator is known to saturate up to 90° on non-protocol footage
            // (DESIGN_LIMITATIONS L-25), past ViewGeometry.MAX_YAW_DEG (60° — the hard math
            // limit for the 1/cos correction). Clamp for xScale computation only so the
            // harness can still print per-rep metrics for these reps instead of crashing;
            // the printed yawEstimated/yawUsed above stay UNCLAMPED so the saturation is
            // visible, and passesYawGate (the real 30° drill-policy gate) is computed from
            // the unclamped value.
            val yawClamped = yawUsed.coerceIn(-ViewGeometry.MAX_YAW_DEG, ViewGeometry.MAX_YAW_DEG)
            val xScale = ViewGeometry(seq.aspectRatio, yawClamped).xScale
            val metrics = StrokeMetrics.compute(
                seq.frames, stroke, handedness, xScale, seq.frameIntervalMs
            )

            val forwardSwingMs = (stroke.peakFrame - stroke.startFrame) * seq.frameIntervalMs.toDouble()
            val strokeTotalMs = (stroke.endFrame - stroke.startFrame) * seq.frameIntervalMs.toDouble()
            val phases = mapOf(
                BaselineDeriver.PHASE_FORWARD_SWING_MS to forwardSwingMs,
                BaselineDeriver.PHASE_STROKE_TOTAL_MS to strokeTotalMs
            )

            val peakTimestampMs = seq.frames.getOrNull(stroke.peakFrame)?.timestampMs
            val yawEstStr = yawEstimated?.let { "%.1f".format(it) } ?: "null"
            val fallbackNote = if (usedFallbackZero) " (yaw unmeasurable — used 0f fallback for xScale)" else ""
            val clampNote = if (yawClamped != yawUsed) " (clamped to ${"%.1f".format(yawClamped)} for xScale — ViewGeometry.MAX_YAW_DEG=${ViewGeometry.MAX_YAW_DEG})" else ""
            val metricsStr = metrics.entries.joinToString(", ") { (k, v) -> "$k=${"%.2f".format(v)}" }
            println(
                "rep[$index] peakFrame=${stroke.peakFrame} startFrame=${stroke.startFrame} " +
                    "endFrame=${stroke.endFrame} peakTimestampMs=$peakTimestampMs " +
                    "yawEstimated=$yawEstStr yawUsed=${"%.1f".format(yawUsed)}$fallbackNote$clampNote " +
                    "passesYawGate=$passesYawGate " +
                    "cameraAngle=${cameraAngle?.let { "%.1f".format(it) } ?: "null"} passesSideCheck=$passesSideCheck " +
                    "forward_swing_ms=${"%.1f".format(forwardSwingMs)} stroke_total_ms=${"%.1f".format(strokeTotalMs)} " +
                    metricsStr
            )

            RepInfo(index, stroke, yawEstimated, yawUsed, passesYawGate, passesSideCheck, metrics, phases)
        }

        // === Outlier diagnostics over the gated reps (reproduces BaselineDeriver's
        // private isOutlier logic per-key so we can see WHICH key kicks each rep out) ===
        val gatedReps = repInfos.filter { it.passesYawGate && (!requireSideView || it.passesSideCheck) }
        println()
        println("=== Outlier diagnostics (gated reps: ${gatedReps.size}/${repInfos.size}) ===")

        if (gatedReps.isEmpty()) {
            println("(no gated reps — nothing to compute stats over)")
        } else {
            val metricStats = statsPerKey(gatedReps.map { it.metrics })
            val phaseStats = statsPerKey(gatedReps.map { it.phases })

            println("--- metric mean/std (n=${gatedReps.size}) ---")
            for ((key, stats) in metricStats) {
                println("$key: mean=${"%.2f".format(stats.mean)} std=${"%.2f".format(stats.std)}")
            }
            println("--- phase mean/std (n=${gatedReps.size}) ---")
            for ((key, stats) in phaseStats) {
                println("$key: mean=${"%.2f".format(stats.mean)} std=${"%.2f".format(stats.std)}")
            }

            println("--- per-rep z-scores (|z| > 2.0 flagged) ---")
            for (rep in gatedReps) {
                val zEntries = mutableListOf<String>()
                var anyOutlier = false
                for ((key, value) in rep.metrics) {
                    val s = metricStats[key] ?: continue
                    if (s.std <= 0.0) continue
                    val z = (value - s.mean) / s.std
                    if (abs(z) > 2.0) anyOutlier = true
                    zEntries += "$key=z${"%.2f".format(z)}${if (abs(z) > 2.0) "*" else ""}"
                }
                for ((key, value) in rep.phases) {
                    val s = phaseStats[key] ?: continue
                    if (s.std <= 0.0) continue
                    val z = (value - s.mean) / s.std
                    if (abs(z) > 2.0) anyOutlier = true
                    zEntries += "$key=z${"%.2f".format(z)}${if (abs(z) > 2.0) "*" else ""}"
                }
                println("rep[${rep.index}] outlier=$anyOutlier ${zEntries.joinToString(", ")}")
            }
        }

        // === Ground truth: BaselineDeriver.deriveFromMetrics directly (minRepCount=1 so it
        // never throws for being short — we want to see excludedRepIndices/repCount, not a
        // thrown exception) ===
        println()
        println("=== BaselineDeriver.deriveFromMetrics ground truth (minRepCount=1) ===")
        if (gatedReps.isEmpty()) {
            println("(no gated reps — cannot call deriveFromMetrics, it requires >= 1 rep)")
        } else {
            val derived = BaselineDeriver.deriveFromMetrics(
                repMetrics = gatedReps.map { it.metrics },
                repPhaseDurations = gatedReps.map { it.phases },
                drillType = "forehand_drive_rtm",
                createdAtMs = 1L,
                drillerHandedness = handedness.baselineString,
                minRepCount = 1,
                outlierSigmaThreshold = 2.0
            )
            println(
                "repCount=${derived.repCount} excludedRepIndices=${derived.excludedRepIndices} " +
                    "(indices are into the ${gatedReps.size} gated reps list, not the original stroke list) " +
                    "qualityScore=${"%.3f".format(derived.qualityScore)}"
            )
        }

        // === Final outcome: the exact call LiveCalibrationActivity makes ===
        println()
        println("=== DrillCalibrator.calibrateChecked (the real calibration path) ===")
        println(
            "params: drillType=forehand_drive_rtm createdAtMs=1 handedness=RIGHT " +
                "minRepCount=$minRepCount cameraYawDeg=${yawOverride ?: "null (per-rep auto-estimate)"} " +
                "requireSideView=$requireSideView"
        )
        val outcome = DrillCalibrator.calibrateChecked(
            sequence = seq,
            drillType = "forehand_drive_rtm",
            createdAtMs = 1L,
            handedness = handedness,
            minRepCount = minRepCount,
            cameraYawDeg = yawOverride,
            requireSideView = requireSideView
        )
        when (outcome) {
            is CalibrationOutcome.Success -> {
                val baseline = outcome.baseline
                println(
                    "Success: repCount=${baseline.repCount} excludedRepIndices=${baseline.excludedRepIndices} " +
                        "qualityScore=${"%.3f".format(baseline.qualityScore)}"
                )
            }
            is CalibrationOutcome.PlacementError -> println("PlacementError: ${outcome.message}")
            is CalibrationOutcome.Failed -> println("Failed: ${outcome.message}")
        }

        assertTrue(true, "diagnostic-only harness — printed output above is the deliverable")
    }

    private fun printHeader(seq: PoseSequence2D) {
        val framesWithAllScored = seq.frames.count { frame ->
            frame.keypoints.size >= 17 && frame.keypoints.take(17).all { it.score >= 0.3f }
        }
        val framesWithAnyLowScore = seq.frames.count { frame ->
            frame.keypoints.isNotEmpty() && frame.keypoints.any { it.score < 0.3f }
        }
        val fraction = if (seq.frames.isNotEmpty()) framesWithAllScored.toDouble() / seq.frames.size else 0.0

        println("=== CalibrationDiagnosticsHarness: ${seq.videoName} ===")
        println(
            "videoName=${seq.videoName} intervalMs=${seq.intervalMs} totalFrames=${seq.totalFrames} " +
                "aspectRatio=${"%.4f".format(seq.aspectRatio)} frames=${seq.frames.size}"
        )
        println(
            "tracking quality: ${"%.1f".format(fraction * 100)}% of frames have all 17 keypoints " +
                "score>=0.3 (${framesWithAllScored}/${seq.frames.size}); " +
                "${framesWithAnyLowScore} frames have at least one keypoint score<0.3"
        )
    }

    /** Prints, for one filter stage, which peakFrames present in [before] are absent from [after]. */
    private fun printDroppedPeaks(label: String, before: List<Stroke2D>, after: List<Stroke2D>) {
        val afterPeaks = after.map { it.peakFrame }.toSet()
        val dropped = before.filter { it.peakFrame !in afterPeaks }.map { it.peakFrame }
        println("$label: ${dropped.size} peakFrames=$dropped")
    }

    /** Reproduces BaselineDeriver's private statsOf (sample std, n-1) over per-rep metric maps. */
    private fun statsPerKey(reps: List<Map<String, Double>>): Map<String, MetricStats> {
        val byKey = mutableMapOf<String, MutableList<Double>>()
        for (rep in reps) {
            for ((key, value) in rep) {
                byKey.getOrPut(key) { mutableListOf() }.add(value)
            }
        }
        return byKey.mapValues { (_, values) ->
            val n = values.size
            val mean = values.sum() / n
            val std = if (n <= 1) 0.0 else sqrt(values.sumOf { (it - mean) * (it - mean) } / (n - 1))
            MetricStats(mean = mean, std = std, min = values.min(), max = values.max(), sampleCount = n)
        }
    }
}
