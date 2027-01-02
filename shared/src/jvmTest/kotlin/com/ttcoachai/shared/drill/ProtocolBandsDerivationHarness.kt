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
 *   -Pttc.bands.json=Videos/video_3/video_3_poses_mediapipe_lite_i17.json,Videos/video_4/video_4_poses_mediapipe_lite_i17.json[,device:<path>...]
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

    private class ClipResult(val name: String, val kept: List<Map<String, Double>>, val keptWithoutNew: Int, val placed: Int)

    private val lowerOnly = listOf(DrillMetrics.METRIC_ELBOW_WINDUP, DrillMetrics.METRIC_ELBOW_WORK)
    private val newKeys = lowerOnly.toSet()

    private fun percentile(sorted: List<Double>, p: Double): Double {
        if (sorted.isEmpty()) return Double.NaN
        val pos = p * (sorted.size - 1)
        val lo = kotlin.math.floor(pos).toInt()
        val hi = kotlin.math.ceil(pos).toInt()
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo)
    }

    private fun runClip(path: String, print: Boolean): ClipResult? {
        val handedness = Handedness.RIGHT
        val definition = ForehandDrive.DEFINITION.copy(id = "forehand_drive_rtm")
        val pipeline = MovementRepPipeline(definition, StrokeDetector2D().asMovementDetector())
        val maxYaw = DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG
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
        val placed = withYaw.mapNotNull { (s, y) -> if (y != null && abs(y) <= maxYaw) s to y else null }
        println("yaw gate (<= ${maxYaw} deg): passed ${placed.size}/${stationary.size}")
        if (placed.isEmpty()) { println("NO reps passed yaw gate"); return null }
        val repMetrics = placed.map { (stroke, yaw) ->
            val xScale = ViewGeometry(seq.aspectRatio, yaw).xScale
            StrokeMetrics.compute(seq.frames, stroke, handedness, xScale, seq.intervalMs)
        }
        val repPhases = placed.map { (s, _) ->
            mapOf(
                BaselineDeriver.PHASE_FORWARD_SWING_MS to (s.peakFrame - s.startFrame) * seq.intervalMs.toDouble(),
                BaselineDeriver.PHASE_STROKE_TOTAL_MS to (s.endFrame - s.startFrame) * seq.intervalMs.toDouble()
            )
        }
        fun derive(m: List<Map<String, Double>>) = BaselineDeriver.deriveFromMetrics(
            repMetrics = m, repPhaseDurations = repPhases,
            drillType = definition.id, createdAtMs = 1L,
            drillerHandedness = handedness.baselineString,
            minRepCount = 1, outlierSigmaThreshold = 2.0
        )
        val derived = derive(repMetrics)
        val excluded = derived.excludedRepIndices.toSet()
        val kept = repMetrics.filterIndexed { i, _ -> i !in excluded }
        val withoutNew = derive(repMetrics.map { it.filterKeys { k -> k !in newKeys } })
        val keptWithoutNew = repMetrics.size - withoutNew.excludedRepIndices.size
        println("2-sigma excluded=${derived.excludedRepIndices}; KEPT n=${kept.size} (with new keys) vs $keptWithoutNew (without elbow_windup/elbow_work) of ${repMetrics.size}")
        if (print) printTable("per-clip $path (kept n=${kept.size})", kept)
        return ClipResult(path, kept, keptWithoutNew, placed.size)
    }

    private fun groupReport(label: String, results: List<ClipResult>) {
        val pooled = results.flatMap { it.kept }
        println()
        println("######## GROUP $label: clips=${results.size} pooled kept n=${pooled.size} (without new keys: ${results.sumOf { it.keptWithoutNew }}) ########")
        printTable("pooled $label", pooled)
        println("--- two-sided: group | key | n | mean | sigma | mean-2s | mean+2s | OLD band ---")
        // v6 is the last wind-up-sampled set, comparable with the metrics derived here.
        val old = ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V6
        for (key in DrillMetrics.ALL_KEYS) {
            if (key in lowerOnly) continue
            val s = stat(pooled.mapNotNull { it[key] })
            val o = old[key]
            println("twosided | $label | $key | ${s.n} | ${f(s.mean)} | ${f(s.std)} | ${f(s.mean - 2 * s.std)} | ${f(s.mean + 2 * s.std)} | ${o?.let { "${f(it.start)}..${f(it.endInclusive)}" } ?: "none"}")
        }
        for (key in lowerOnly) {
            val vals = pooled.mapNotNull { it[key] }
            val sorted = vals.sorted()
            val s = stat(vals)
            val c2 = s.mean - 2 * s.std
            val p5 = percentile(sorted, 0.05)
            println("loweronly | $label | $key | n=${s.n} | mean=${f(s.mean)} | sigma=${f(s.std)} | min=${f(sorted.firstOrNull() ?: Double.NaN)} | mean-2s=${f(c2)} | p5=${f(p5)}")
            for (r in results) {
                val v = r.kept.mapNotNull { it[key] }
                val cm = stat(v).mean
                val b2 = v.count { it < c2 }
                val b5 = v.count { it < p5 }
                println("loweronly-clip | $label | $key | ${r.name.substringAfterLast('/')} | n=${v.size} | mean=${f(cm)} | below(mean-2s)=$b2/${v.size} | below(p5)=$b5/${v.size}")
            }
        }
    }

    @Test
    fun deriveProtocolBands() {
        val prop = System.getProperty("ttc.bands.json")
        if (prop.isNullOrBlank()) {
            println("ProtocolBandsDerivationHarness: skipped — pass -Pttc.bands.json=a.json,b.json")
            return
        }
        fun paths(p: String?) = p.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        // Entries prefixed "device:" form a SEPARATE reference group (never pooled with protocol).
        val all = paths(prop)
        val protocol = all.filter { !it.startsWith("device:") }.mapNotNull { runClip(it, print = true) }
        groupReport("protocol", protocol)
        val device = all.filter { it.startsWith("device:") }.mapNotNull { runClip(it.removePrefix("device:"), print = true) }
        if (device.isNotEmpty()) groupReport("device", device)

        println()
        println("=== Current ShippedBaselines.defaultBands() ===")
        val defaults = ShippedBaselines.defaultBands()
        for (key in DrillMetrics.ALL_KEYS) {
            val r = defaults[key]
            println("$key | ${r?.let { "${f(it.start)}..${f(it.endInclusive)}" } ?: "none"}")
        }
    }
}
