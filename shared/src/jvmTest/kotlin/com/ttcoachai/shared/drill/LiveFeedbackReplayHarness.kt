package com.ttcoachai.shared.drill

import com.ttcoachai.shared.io.PoseJsonV2Parser
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PoseSequence2D
import java.io.File
import java.util.Locale
import kotlin.math.sqrt
import kotlin.test.Test

/**
 * Replays ANY schema-v2 pose JSON through the live path of a "standard" (uncalibrated) drill, as
 * `LiveTrainingController` runs it: [CameraPlacementMonitor] + [PlacementGate] + [LiveDrillSession]
 * with `cameraYawDeg = null`, interval cadence and every correction type enabled. Prints what was
 * measured and what would have been said. Voice-busy handling and the drill's focus filter are not
 * modelled (use `ttc.replay.bands` to restrict the bands).
 *
 * With `ttc.replay.view=auto` a [ViewPlacementTracker] replaces the monitor and gate, and the session
 * reads the view from its `onStroke` (no focus filter: every view cue is allowed).
 *
 * Not a regression test: it asserts nothing about tuning and prints one line when
 * `ttc.replay.json` is absent.
 *
 * Properties (forwarded by shared/build.gradle.kts):
 * - `ttc.replay.json`   pose JSON, absolute or relative to the repo root (required to run)
 * - `ttc.replay.drill`  `general` (default: the low-stance topspin drill, shipped bands and profile)
 *   | `short_swing`, `big_swing` (the other two topspin drills)
 *   | `general_v7` (the former topspin norm, the owner's) | `general_v6` (the old General drill)
 *   | `drive_low`, `drive_high` (the two forehand drive drills) | `drive` (the pooled drive fallback)
 * - `ttc.replay.gate`   `on` (default) | `off`
 * - `ttc.replay.hand`   `R` (default) | `L`
 * - `ttc.replay.bands`  `key=lo:hi,key=lo:hi` (`inf` allowed for hi); replaces the drill's bands
 * - `ttc.replay.view`   `off` (default) | `auto`
 *
 * Run: `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.LiveFeedbackReplayHarness" \
 *   -Pttc.replay.json=<pose.json> [-Pttc.replay.drill=general_v6]`
 */
class LiveFeedbackReplayHarness {

    @Test
    fun replayLiveFeedback() {
        val path = System.getProperty("ttc.replay.json")
        if (path.isNullOrBlank()) {
            println("LiveFeedbackReplayHarness: skipped, pass -Pttc.replay.json=<schema-v2 pose JSON>")
            return
        }
        // jvmTest runs in the shared/ module dir, so "../" reaches the repo root.
        val file = File(path).let { if (it.isAbsolute) it else File("../$path") }
        require(file.exists()) { "Missing pose JSON: ${file.absolutePath}" }

        val drill = option("ttc.replay.drill", "general", "general_v7", "general_v6", "drive", "drive_low", "drive_high", "big_swing", "short_swing")
        val gateOn = option("ttc.replay.gate", "on", "off") == "on"
        val handedness = if (option("ttc.replay.hand", "R", "L") == "L") Handedness.LEFT else Handedness.RIGHT
        val profile = MovementProfile.forKey(
            if (drill == "general_v6") MovementProfile.GENERAL else ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE
        )
        val bands = System.getProperty("ttc.replay.bands")?.takeIf { it.isNotBlank() }?.let { parseBands(it) }
            ?: when (drill) {
                "general_v7" -> ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7
                "general_v6" -> ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V6
                "drive" -> ShippedBaselines.FOREHAND_DRIVE_BANDS
                "drive_low" -> ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS
                "drive_high" -> ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS
                "big_swing" -> ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS
                "short_swing" -> ShippedBaselines.FOREHAND_TOPSPIN_SHORT_SWING_BANDS
                else -> ShippedBaselines.protocolDefaultBands()
            }

        val viewAuto = option("ttc.replay.view", "off", "auto") == "auto"

        replay(PoseJsonV2Parser.parse(file.readText()), file.name, drill, bands, profile, handedness, gateOn, viewAuto)
    }

    private fun replay(
        seq: PoseSequence2D,
        fileName: String,
        drill: String,
        bands: Map<String, ClosedRange<Double>>,
        profile: MovementProfile,
        handedness: Handedness,
        gateOn: Boolean,
        viewAuto: Boolean
    ) {
        println("=== Replay: $fileName ===")
        println(
            "frames=${seq.frames.size} intervalMs=${seq.intervalMs} aspect=${fmt(seq.aspectRatio)} " +
                "drill=$drill hand=$handedness gate=${if (gateOn) "on" else "off"} " +
                "view=${if (viewAuto) "auto" else "off"} " +
                "hip=${profile.hipTravelMaxTorso} posture=${profile.postureSampling}"
        )
        println("bands: " + bands.entries.joinToString(" ") { (k, v) -> "$k=${fmt(v.start)}:${fmt(v.endInclusive)}" })

        val monitor = CameraPlacementMonitor(seq.aspectRatio)
        val gate = PlacementGate()
        if (!gateOn) gate.bypass()
        val tracker = if (viewAuto) ViewPlacementTracker(seq.aspectRatio, handedness) else null
        if (!gateOn) tracker?.bypass()
        val session = LiveDrillSession(
            baseline = BandBaselineSynthesizer.fromBands(bands),
            aspectRatio = seq.aspectRatio,
            rules = emptyList(),
            handedness = handedness,
            lang = FeedbackLang.EN,
            hipTravelMaxTorso = profile.hipTravelMaxTorso,
            metricBands = bands,
            placementProvider = {
                !gateOn || (tracker?.allowsFeedback ?: (monitor.state != PlacementState.NOT_SIDE_ON))
            },
            postureSampling = profile.postureSampling,
            viewProvider = tracker?.let { t -> { angle: Float? -> t.onStroke(angle) } }
        )
        val reps = mutableListOf<RepEvent>()
        session.onRep = { reps += it }

        val spoken = mutableListOf<SpokenFeedback>()
        val placements = mutableListOf<String>()
        var lastPlacement: PlacementState? = null
        var gateStartMs: Long? = null
        val statuses = mutableListOf<String>()
        var lastStatus: ViewStatus? = null
        for (frame in seq.frames) {
            val placement = monitor.onFrame(frame.keypoints, frame.timestampMs)
            if (placement != lastPlacement) {
                placements += "${frame.timestampMs} $placement p20=${monitor.lastP20Deg?.let { fmt(it) } ?: "-"}"
                lastPlacement = placement
            }
            gate.update(placement, frame.timestampMs)
            if (tracker != null) {
                val status = tracker.onFrame(frame.keypoints, frame.timestampMs)
                if (status != lastStatus) {
                    statuses += "${frame.timestampMs} $status"
                    lastStatus = status
                }
            }
            val started = tracker?.isStarted ?: (gate.state == GateState.STARTED)
            if (!started) continue
            if (gateStartMs == null) gateStartMs = frame.timestampMs
            spoken += session.onFrame(frame.keypoints, frame.timestampMs)
        }

        println("gate start ms: ${gateStartMs ?: "never"}")
        println("placement changes: " + placements.joinToString("; "))
        if (tracker != null) println("view status changes: " + statuses.joinToString("; "))

        println("--- reps ---")
        reps.forEachIndexed { i, rep ->
            val metrics = rep.metrics.entries.joinToString(" ") { (k, v) -> "$k=${fmt(v)}" }
            val cues = rep.cues.joinToString(", ") { "${it.metricKey} ${it.direction}" }
            val view = rep.cameraView?.let { " view=$it" } ?: ""
            val learning = rep.learning?.let { " learning ${it.collected}/${it.needed}" } ?: ""
            println(
                "#${i + 1} peakMs=${rep.peakMs} ${if (rep.placementOk) "ok" else "excluded"}$view$learning " +
                    "$metrics | cues: $cues"
            )
        }

        val scored = reps.filter { it.placementOk && it.learning == null }
        val clean = scored.count { it.cues.isEmpty() }
        println(
            "reps=${reps.size} clean=$clean flagged=${scored.size - clean} " +
                "learning=${reps.count { it.learning != null }} excluded=${reps.count { !it.placementOk }}"
        )
        val cueCounts = scored.flatMap { it.cues }.groupingBy { "${it.metricKey} ${it.direction}" }.eachCount()
        println("cue counts: " + cueCounts.entries.joinToString(", ") { "${it.key}=${it.value}" })

        println("--- metrics over placementOk reps ---")
        for (key in DrillMetrics.ALL_KEYS + DrillMetrics.HAND_HEIGHT_KEYS) {
            val values = reps.filter { it.placementOk }.mapNotNull { it.metrics[key] }.sorted()
            if (values.isEmpty()) continue
            val n = values.size
            val mean = values.average()
            val median = (values[(n - 1) / 2] + values[n / 2]) / 2.0
            val sd = if (n < 2) 0.0 else sqrt(values.sumOf { (it - mean) * (it - mean) } / (n - 1))
            println(
                "$key n=$n median=${fmt(median)} mean=${fmt(mean)} sd=${fmt(sd)} " +
                    "min=${fmt(values.first())} max=${fmt(values.last())} " +
                    "mean+-2sd=${fmt(mean - 2 * sd)}..${fmt(mean + 2 * sd)}"
            )
        }

        println("--- spoken/text items ---")
        for (item in spoken) {
            val what = item.cue?.let { "${it.metricKey} ${it.direction}" } ?: "praise"
            println("${item.timestampMs} $what: ${item.message}")
        }
    }

    private fun option(property: String, vararg allowed: String): String {
        val value = System.getProperty(property)?.takeIf { it.isNotBlank() } ?: return allowed.first()
        require(value in allowed) { "$property must be one of ${allowed.joinToString()}, got '$value'" }
        return value
    }

    private fun parseBands(spec: String): Map<String, ClosedRange<Double>> =
        spec.split(",").associate { entry ->
            val key = entry.substringBefore("=").trim()
            requireBands(key in DrillMetrics.ALL_KEYS) {
                "unknown key '$key', known: ${DrillMetrics.ALL_KEYS.joinToString()}"
            }
            val limits = entry.substringAfter("=", "").split(":").map { it.trim() }
            val lo = limits.getOrNull(0)?.toDoubleOrNull()
            val hi = limits.getOrNull(1)?.let { if (it == "inf") Double.POSITIVE_INFINITY else it.toDoubleOrNull() }
            requireBands(limits.size == 2 && lo != null && hi != null) { "expected $key=lo:hi, got '$entry'" }
            key to lo!!..hi!!
        }

    /** Like `require`, but also prints the message: Gradle's console shows only the exception class. */
    private fun requireBands(ok: Boolean, message: () -> String) {
        if (ok) return
        val text = "ttc.replay.bands: ${message()}"
        println(text)
        throw IllegalArgumentException(text)
    }

    private fun fmt(value: Number): String {
        val d = value.toDouble()
        return if (d.isInfinite()) "inf" else String.format(Locale.ROOT, "%.2f", d)
    }
}
