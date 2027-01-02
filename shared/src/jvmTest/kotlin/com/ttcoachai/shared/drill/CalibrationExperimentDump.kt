package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.CameraAngleEstimator
import com.ttcoachai.shared.analysis.SignalMath
import com.ttcoachai.shared.detection.StrokeDetector2D
import com.ttcoachai.shared.io.PoseJsonV2Parser
import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.PoseSequence2D
import com.ttcoachai.shared.models.ViewGeometry
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test

/**
 * Experiment-data dump harness: for each schema-v2 pose JSON listed in `-Pttc.dump.json`
 * (comma-separated, repo-root-relative or absolute), runs the SAME stage chain as
 * [CalibrationDiagnosticsHarness] (StrokeDetector2D -> ForwardStrokeFilter -> RepFilter ->
 * LocomotionFilter) and writes one hand-built JSON file per clip with per-rep production
 * metrics plus a per-frame diagnostic series (wrist speed, elbow angle, shoulder width,
 * wrist x/y) around each stationary rep, for offline threshold/tuning experiments.
 *
 * Not a regression test: with the property absent it prints one line and returns (always
 * green in normal CI/local runs), same convention as [CalibrationDiagnosticsHarness].
 *
 * Run: `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.CalibrationExperimentDump" \
 *   -Pttc.dump.json=Videos/video_5/video_5_poses_mediapipe_lite.json,Videos/video_5/video_5_poses_rtm.json`
 */
class CalibrationExperimentDump {

    @Test
    fun dumpPerRepData() {
        val jsonPathsProp = System.getProperty("ttc.dump.json")
        if (jsonPathsProp.isNullOrBlank()) {
            println(
                "CalibrationExperimentDump: skipped — pass -Pttc.dump.json=<comma-separated schema-v2 " +
                    "pose JSON paths> (e.g. Videos/video_5/video_5_poses_mediapipe_lite.json) to dump data."
            )
            return
        }

        val outDirPath = System.getProperty("ttc.dump.out")
            ?: "/private/tmp/claude-501/-Users-itsurkan-Dev-personal-TT-Coach/" +
                "b6bbdc97-f43e-4261-bb6d-6ed165c6f212/scratchpad/dumps"
        val outDir = File(outDirPath)
        outDir.mkdirs()

        val handedness = Handedness.RIGHT

        for (rawPath in jsonPathsProp.split(",").map { it.trim() }.filter { it.isNotEmpty() }) {
            val rawFile = File(rawPath)
            // Gradle's jvmTest working directory is the `shared/` module dir, so `../`
            // reaches the repo root (same trick as CalibrationDiagnosticsHarness).
            val file = if (rawFile.isAbsolute) rawFile else File("../$rawPath")
            require(file.exists()) {
                "Missing ${file.path} (absolute: ${file.absolutePath}, cwd: ${File(".").absolutePath}) " +
                    "— pass -Pttc.dump.json=<path relative to repo root, or absolute>"
            }

            val seq = PoseJsonV2Parser.parse(file.readText())
            dumpOneClip(seq, handedness, outDir)
        }
    }

    private fun dumpOneClip(seq: PoseSequence2D, handedness: Handedness, outDir: File) {
        // === Stage chain, identical to CalibrationDiagnosticsHarness ===
        val detected = StrokeDetector2D().detect(seq.frames, handedness, seq.aspectRatio, seq.intervalMs)
        val forward = ForwardStrokeFilter.filter(detected, seq.frames, handedness)
        val banded = RepFilter.filter(forward)
        val stationary = LocomotionFilter.filterStationary(banded, seq.frames, seq.aspectRatio)

        val repsJson = mutableListOf<String>()
        var passingYawCount = 0

        stationary.forEachIndexed { index, stroke ->
            val yawEstimated = CameraAngleEstimator.estimateYawForStroke(
                seq.frames, stroke, seq.aspectRatio, seq.intervalMs
            )
            val passesYawGate = yawEstimated?.let {
                abs(it) <= DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG
            } ?: false
            if (passesYawGate) passingYawCount++

            val yawClamped = (yawEstimated ?: 0f).coerceIn(-ViewGeometry.MAX_YAW_DEG, ViewGeometry.MAX_YAW_DEG)
            val xScale = ViewGeometry(seq.aspectRatio, yawClamped).xScale

            // Exactly what MovementCalibrator builds per rep.
            val metrics = DrillMetrics.extractAtPeak(
                seq.frames, stroke.peakFrame, handedness, xScale, seq.intervalMs
            ) + DerivedMetrics.merge(seq.frames, stroke, handedness, xScale)

            val forwardSwingMs = (stroke.peakFrame - stroke.startFrame) * seq.intervalMs.toDouble()
            val strokeTotalMs = (stroke.endFrame - stroke.startFrame) * seq.intervalMs.toDouble()

            val coilStartWidth = medianShoulderWidth(seq, stroke.startFrame, xScale)
            val coilEndWidth = medianShoulderWidth(seq, stroke.endFrame, xScale)

            val nextStartFrame = stationary.getOrNull(index + 1)?.startFrame
            val peakTimestampMs = seq.frames.getOrNull(stroke.peakFrame)?.timestampMs

            val seriesStart = (stroke.startFrame - msToFrames(500L, seq.intervalMs)).coerceAtLeast(0)
            val seriesEnd = (stroke.endFrame + msToFrames(1200L, seq.intervalMs)).coerceAtMost(seq.frames.lastIndex)
            val wristSpeedSeries = wristSpeedTorsoLengthsPerSec(seq.frames, handedness, xScale, seq.intervalMs)

            val seriesJson = mutableListOf<String>()
            for (f in seriesStart..seriesEnd) {
                seriesJson += seriesFrameJson(seq.frames[f], f, handedness, xScale, wristSpeedSeries)
            }

            val metricsJson = metricsMapToJson(metrics)
            val phasesJson = "{" +
                "\"forward_swing_ms\":${numStr(forwardSwingMs)}," +
                "\"stroke_total_ms\":${numStr(strokeTotalMs)}" +
                "}"

            val sb = StringBuilder()
            sb.append("{")
            sb.append("\"index\":$index,")
            sb.append("\"startFrame\":${stroke.startFrame},")
            sb.append("\"peakFrame\":${stroke.peakFrame},")
            sb.append("\"endFrame\":${stroke.endFrame},")
            sb.append("\"peakTimestampMs\":${peakTimestampMs ?: "null"},")
            sb.append("\"peakSpeed\":${numStr(stroke.peakSpeed.toDouble())},")
            sb.append("\"nextStartFrame\":${nextStartFrame ?: "null"},")
            sb.append("\"yawEstimated\":${yawEstimated?.let { numStr(it.toDouble()) } ?: "null"},")
            sb.append("\"passesYawGate\":$passesYawGate,")
            sb.append("\"xScale\":${numStr(xScale.toDouble())},")
            sb.append("\"metrics\":$metricsJson,")
            sb.append("\"phases\":$phasesJson,")
            if (coilStartWidth != null) sb.append("\"coilStartWidth\":${numStr(coilStartWidth.toDouble())},")
            if (coilEndWidth != null) sb.append("\"coilEndWidth\":${numStr(coilEndWidth.toDouble())},")
            sb.append("\"series\":[${seriesJson.joinToString(",")}]")
            sb.append("}")
            repsJson += sb.toString()
        }

        val stageCountsJson = "{" +
            "\"detected\":${detected.size}," +
            "\"forward\":${forward.size}," +
            "\"banded\":${banded.size}," +
            "\"stationary\":${stationary.size}" +
            "}"

        val modelSlug = seq.model.replace(Regex("[^A-Za-z0-9]"), "_")
        val clipSlug = seq.videoName.substringBeforeLast('.')
        val outFile = File(outDir, "${clipSlug}_${modelSlug}_reps.json")

        val fileJson = StringBuilder()
        fileJson.append("{")
        fileJson.append("\"clip\":${jsonStr(seq.videoName)},")
        fileJson.append("\"model\":${jsonStr(seq.model)},")
        fileJson.append("\"intervalMs\":${seq.intervalMs},")
        fileJson.append("\"aspectRatio\":${numStr(seq.aspectRatio.toDouble())},")
        fileJson.append("\"totalFrames\":${seq.totalFrames},")
        fileJson.append("\"stageCounts\":$stageCountsJson,")
        fileJson.append("\"reps\":[${repsJson.joinToString(",")}]")
        fileJson.append("}")

        outFile.writeText(fileJson.toString())

        println(
            "CalibrationExperimentDump: clip=${seq.videoName} model=${seq.model} " +
                "stageCounts=$stageCountsJson reps=${stationary.size} passingYawGate=$passingYawCount " +
                "-> ${outFile.absolutePath}"
        )
    }

    /**
     * Per-frame smoothed wrist speed in torso-lengths/sec, over the FULL sequence, using
     * the given (per-rep) [xScale]. StrokeDetector2D/MovementDetector compute this same
     * quantity internally (torso-lengths/sec, DOMINANT_WRIST signal keypoint, 300ms
     * centered-box smoothing) but expose no public per-frame series — this re-implements
     * the identical formula/constants (rawSpeeds + smooth from
     * shared/.../detection/MovementDetector.kt) so the dump can report it without
     * depending on private internals. Returns null when torso length is never measurable.
     */
    private fun wristSpeedTorsoLengthsPerSec(
        frames: List<PoseFrame2D>,
        handedness: Handedness,
        xScale: Float,
        intervalMs: Long,
        minScore: Float = AngleCalculations2D.DEFAULT_MIN_SCORE,
        smoothingWindowMs: Long = 300L
    ): FloatArray? {
        if (frames.size < 2) return null
        val torsoLen = SignalMath.medianTorsoLength(frames, xScale, minScore) ?: return null
        val wristIdx = Coco17.wrist(handedness)
        val dtSec = intervalMs / 1000f
        val raw = FloatArray(frames.size)
        for (i in 1 until frames.size) {
            val prev = frames[i - 1].keypoints.getOrNull(wristIdx)
            val curr = frames[i].keypoints.getOrNull(wristIdx)
            raw[i] = if (prev == null || curr == null || prev.score < minScore || curr.score < minScore) {
                0f
            } else {
                hypot((curr.x - prev.x) * xScale, curr.y - prev.y) / torsoLen / dtSec
            }
        }
        val window = msToFrames(smoothingWindowMs, intervalMs)
        return smoothCentered(raw, window)
    }

    /** Centered box-average, mirroring MovementDetector.smooth bit-for-bit. */
    private fun smoothCentered(raw: FloatArray, window: Int): FloatArray {
        if (window <= 1) return raw
        val half = window / 2
        val out = FloatArray(raw.size)
        for (i in raw.indices) {
            val lo = (i - half).coerceAtLeast(0)
            val hi = (i + half).coerceAtMost(raw.lastIndex)
            var sum = 0f
            for (j in lo..hi) sum += raw[j]
            out[i] = sum / (hi - lo + 1)
        }
        return out
    }

    /** ms -> frame count, never below 1 (mirrors MovementDetector.framesFor). */
    private fun shoulderWidth(kp: List<Keypoint2D>, xScale: Float): Float? {
        val ls = kp.getOrNull(Coco17.LEFT_SHOULDER)?.takeIf { it.score >= AngleCalculations2D.DEFAULT_MIN_SCORE } ?: return null
        val rs = kp.getOrNull(Coco17.RIGHT_SHOULDER)?.takeIf { it.score >= AngleCalculations2D.DEFAULT_MIN_SCORE } ?: return null
        return abs(rs.x - ls.x) * xScale
    }

    /** Median shoulder width over the frames within 70 ms of [anchor]; null when none is measurable. */
    private fun medianShoulderWidth(seq: PoseSequence2D, anchor: Int, xScale: Float): Float? {
        val radius = msToFrames(70L, seq.intervalMs)
        val widths = (anchor - radius..anchor + radius)
            .mapNotNull { seq.frames.getOrNull(it) }
            .mapNotNull { shoulderWidth(it.keypoints, xScale) }
        return if (widths.isEmpty()) null else SignalMath.median(widths)
    }

    private fun msToFrames(ms: Long, intervalMs: Long): Int =
        (ms / intervalMs).toInt().coerceAtLeast(1)

    private fun seriesFrameJson(
        frame: PoseFrame2D,
        frameIndex: Int,
        handedness: Handedness,
        xScale: Float,
        wristSpeedSeries: FloatArray?
    ): String {
        val kp = frame.keypoints
        if (kp.isEmpty()) {
            return "{" +
                "\"f\":$frameIndex," +
                "\"t\":${frame.timestampMs}," +
                "\"ws\":null,\"elbow\":null,\"sw\":null,\"wx\":null,\"wy\":null" +
                "}"
        }

        val ws = wristSpeedSeries?.getOrNull(frameIndex)
        val elbow = AngleCalculations2D.elbowAngle(kp, handedness, xScale, AngleCalculations2D.DEFAULT_MIN_SCORE)
        val sw = shoulderWidth(kp, xScale)
        val wrist = kp.getOrNull(Coco17.wrist(handedness))
            ?.takeIf { it.score >= AngleCalculations2D.DEFAULT_MIN_SCORE }
        val wx = wrist?.let { it.x * xScale }
        val wy = wrist?.y

        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"f\":$frameIndex,")
        sb.append("\"t\":${frame.timestampMs},")
        sb.append("\"ws\":${ws?.let { numStr(it.toDouble()) } ?: "null"},")
        sb.append("\"elbow\":${elbow?.let { numStr(it.toDouble()) } ?: "null"},")
        sb.append("\"sw\":${sw?.let { numStr(it.toDouble()) } ?: "null"},")
        sb.append("\"wx\":${wx?.let { numStr(it.toDouble()) } ?: "null"},")
        sb.append("\"wy\":${wy?.let { numStr(it.toDouble()) } ?: "null"}")
        sb.append("}")
        return sb.toString()
    }

    private fun metricsMapToJson(metrics: Map<String, Double>): String =
        "{" + metrics.entries.joinToString(",") { (k, v) -> "${jsonStr(k)}:${numStr(v)}" } + "}"

    /** Plain-decimal number formatting; NaN/Infinity are never expected from these gated extractors. */
    private fun numStr(value: Double): String {
        require(value.isFinite()) { "Refusing to write non-finite number: $value" }
        return if (value == value.toLong().toDouble()) {
            value.toLong().toString()
        } else {
            String.format("%.6f", value)
        }
    }

    private fun jsonStr(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        return "\"$escaped\""
    }
}
