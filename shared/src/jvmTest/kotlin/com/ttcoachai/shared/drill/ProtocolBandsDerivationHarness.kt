package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineDeriver
import com.ttcoachai.shared.analysis.CameraAngleEstimator
import com.ttcoachai.shared.detection.StrokeDetector2D
import com.ttcoachai.shared.drill.movements.ForehandDrive
import com.ttcoachai.shared.io.PoseJsonV2Parser
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.ViewGeometry
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test

/**
 * Print-only harness (no assertions): derives pooled per-metric bands from protocol clips.
 * Each clip goes through the live calibration path (same pipeline, per-rep yaw estimate with
 * the 30 deg gate, same per-rep ViewGeometry xScale, BaselineDeriver 2-sigma exclusion); KEPT
 * reps of all clips are then pooled. Skips silently when the property is absent.
 *
 * Run: ./gradlew :shared:jvmTest --tests "*ProtocolBandsDerivationHarness" \
 *   -Pttc.bands.json=Videos/video_3/video_3_poses_mediapipe_lite_i17.json,Videos/video_4/video_4_poses_mediapipe_lite_i17.json
 */
class ProtocolBandsDerivationHarness {

    private class Stat(val n: Int, val mean: Double, val std: Double)

    private fun stat(values: List<Double>): Stat {
        val n = values.size
        if (n == 0) return Stat(0, Double.NaN, Double.NaN)
        val mean = values.sum() / n
        val std = if (n <= 1) 0.0 else sqrt(values.sumOf { (it - mean) * (it - mean) } / (n - 1))
        return Stat(n, mean, std)
    }

    private fun f(v: Double) = if (v.isNaN()) "   n/a" else "%.2f".format(v)

    private fun printTable(title: String, reps: List<Map<String, Double>>) {
        println("--- $title ---")
        println("metric | n | mean | sigma | mean-2s | mean+2s")
        for (key in DrillMetrics.ALL_KEYS) {
            val s = stat(reps.mapNotNull { it[key] })
            println("$key | ${s.n} | ${f(s.mean)} | ${f(s.std)} | ${f(s.mean - 2 * s.std)} | ${f(s.mean + 2 * s.std)}")
        }
    }

    @Test
    fun deriveProtocolBands() {
        val prop = System.getProperty("ttc.bands.json")
        if (prop.isNullOrBlank()) {
            println("ProtocolBandsDerivationHarness: skipped — pass -Pttc.bands.json=a.json,b.json")
            return
        }
        val handedness = Handedness.RIGHT
        val definition = ForehandDrive.DEFINITION.copy(id = "forehand_drive_rtm")
        val pipeline = MovementRepPipeline(definition, StrokeDetector2D().asMovementDetector())
        val maxYaw = DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG
        val pooled = mutableListOf<Map<String, Double>>()

        for (path in prop.split(",").map { it.trim() }.filter { it.isNotEmpty() }) {
            val raw = File(path)
            val file = if (raw.isAbsolute) raw else File("../$path")
            require(file.exists()) { "Missing ${file.absolutePath}" }
            val seq = PoseJsonV2Parser.parse(file.readText())
            println()
            println("=== CLIP $path ===")
            println("intervalMs=${seq.intervalMs} totalFrames=${seq.totalFrames} frames=${seq.frames.size} aspect=${"%.4f".format(seq.aspectRatio)}")

            val detected = StrokeDetector2D().detect(seq.frames, handedness, seq.aspectRatio, seq.intervalMs)
            val forward = ForwardStrokeFilter.filter(detected, seq.frames, handedness)
            val banded = RepFilter.filter(forward)
            val stationary = pipeline.detectReps(seq, handedness)
            println("stages: detected=${detected.size} forward=${forward.size} banded=${banded.size} stationary(pipeline)=${stationary.size}")

            val withYaw = stationary.map {
                it to CameraAngleEstimator.estimateYawForStroke(seq.frames, it, seq.aspectRatio, seq.intervalMs)
            }
            val yawStr = withYaw.map { (_, y) -> y?.let { "%.1f".format(abs(it)) } ?: "null" }
            println("per-rep |yaw| (deg): $yawStr")
            val yawVals = withYaw.mapNotNull { it.second?.let { y -> abs(y) } }.sorted()
            if (yawVals.isNotEmpty()) {
                println("|yaw| min=${"%.1f".format(yawVals.first())} median=${"%.1f".format(yawVals[yawVals.size / 2])} max=${"%.1f".format(yawVals.last())}")
            }
            val placed = withYaw.mapNotNull { (s, y) -> if (y != null && abs(y) <= maxYaw) s to y else null }
            println("yaw gate (<= ${maxYaw} deg): passed ${placed.size}/${stationary.size}")
            if (placed.isEmpty()) { println("NO reps passed yaw gate"); continue }

            val repMetrics = placed.map { (stroke, yaw) ->
                val xScale = ViewGeometry(seq.aspectRatio, yaw).xScale
                MovementMetrics.extractAtPeak(seq.frames, stroke.peakFrame, handedness, xScale, seq.intervalMs, definition.metrics) +
                    DerivedMetrics.merge(seq.frames, stroke, handedness, xScale, seq.intervalMs)
            }
            val repPhases = placed.map { (s, _) ->
                mapOf(
                    BaselineDeriver.PHASE_FORWARD_SWING_MS to (s.peakFrame - s.startFrame) * seq.intervalMs.toDouble(),
                    BaselineDeriver.PHASE_STROKE_TOTAL_MS to (s.endFrame - s.startFrame) * seq.intervalMs.toDouble()
                )
            }
            val derived = BaselineDeriver.deriveFromMetrics(
                repMetrics = repMetrics, repPhaseDurations = repPhases,
                drillType = definition.id, createdAtMs = 1L,
                drillerHandedness = handedness.baselineString,
                minRepCount = 1, outlierSigmaThreshold = 2.0
            )
            val excluded = derived.excludedRepIndices.toSet()
            val kept = repMetrics.filterIndexed { i, _ -> i !in excluded }
            println("2-sigma excluded (indices into yaw-passing list)=${derived.excludedRepIndices}; KEPT n=${kept.size}" +
                if (kept.size < 6) "  ** < 6 kept reps **" else "")
            printTable("per-clip $path (kept n=${kept.size})", kept)
            pooled += kept
        }

        println()
        println("=== POOLED (kept reps of all clips, n=${pooled.size}) ===")
        printTable("pooled", pooled)

        println()
        println("=== Current ShippedBaselines.defaultBands() ===")
        val defaults = ShippedBaselines.defaultBands()
        for (key in DrillMetrics.ALL_KEYS) {
            val r = defaults[key]
            println("$key | ${r?.let { "${f(it.start)}..${f(it.endInclusive)}" } ?: "none"}")
        }
    }
}
