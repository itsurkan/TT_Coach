package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRule
import com.ttcoachai.shared.analysis.AngleCalculations2D
import com.ttcoachai.shared.analysis.BaselineRuleFactory
import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.CameraViewEstimator
import com.ttcoachai.shared.analysis.FrameInterval
import com.ttcoachai.shared.detection.StrokeDetector2D
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.Keypoint2D
import com.ttcoachai.shared.models.PersonalBaseline
import com.ttcoachai.shared.models.PoseFrame2D
import com.ttcoachai.shared.models.Stroke2D
import com.ttcoachai.shared.models.ViewGeometry

/**
 * Streaming wrapper (Phase 3 tasks A1+A2) over the SAME batch pipeline
 * [ForehandDriveDrillAnalyzer] uses (`StrokeDetector2D.detect -> ForwardStrokeFilter ->
 * RepFilter -> LocomotionFilter`, then per-rep via [DrillRepProcessor]) — feeds camera
 * frames one at a time and emits [SpokenFeedback] incrementally as strokes stabilize.
 *
 * Correctness backbone of Phase 3 live feedback: constructor params/defaults mirror
 * [ForehandDriveDrillAnalyzer] exactly so batch and live stay configured identically
 * (this is what makes the A3 batch-parity gate meaningful).
 */
class LiveDrillSession(
    private val baseline: PersonalBaseline,
    /** Camera frame width/height (keypoints are per-axis normalized). */
    private val aspectRatio: Float,
    rules: List<BaselineRule> = BaselineRuleFactory.defaultRules(baseline),
    private val handedness: Handedness = Handedness.RIGHT,
    private val lang: FeedbackLang = FeedbackLang.EN,
    /** ONE long-lived instance — cadence state spans the whole live session. */
    private val cadence: FeedbackCadencePolicy = FeedbackCadencePolicy(),
    private val detector: StrokeDetector2D = StrokeDetector2D(),
    private val cameraYawDeg: Float? = null,
    private val maxCameraYawDeg: Float = DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG,
    private val hipTravelMaxTorso: Float = LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO,
    private val bufferMs: Long = 4000L,
    /**
     * Optional explicit min..max bands (e.g. custom-drill editor "knees · strike" target)
     * that REPLACE the baseline consistency rule for the given metric key — see
     * [BaselineRuleFactory.applyRangeOverrides]. Each rep carries ONE value per metric key,
     * sampled at that metric's key frame (wind-up / finish / contact — see [KeyFrameMetrics] via
     * `StrokeMetrics.compute`), so a band for a key with no value on the rep has nothing to attach to
     * and is silently unused if passed here.
     * Empty map (default) reproduces the exact pre-existing baseline-only behavior.
     */
    metricBands: Map<String, ClosedRange<Double>> = emptyMap(),
    /**
     * Applied to a rep's cues BEFORE they compete for the cadence window (see
     * [DrillRepProcessor.emitRepFeedback]'s `cuesForCadence` param) — lets a caller mute
     * cues the user has disabled (e.g. a Settings correction-type chip) WITHOUT letting
     * the muted cue still win the cadence race and silently burn the window (that was the
     * live-session bug: a single disabled chip silenced the whole session because the
     * highest-severity cue was picked first, then dropped downstream). Defaults to
     * accept-everything so [ForehandDriveDrillAnalyzer] and every existing caller/test see
     * zero behavior change. Does NOT affect [RepEvent.cues]/[RepEvent.cueCount]/[onRep] —
     * those stay unfiltered for diagnostics and rep flagging.
     */
    private val cueFilter: (FeedbackCue) -> Boolean = { true },
    /**
     * "Camera is side-on right now" — queried once per rep at emit time, after [viewProvider]. When false the rep is
     * marked `placementOk=false` (same flag as the per-rep yaw gate, so downstream treats both as
     * excluded), its cues are emptied and the cadence is not offered. Default: always allowed.
     */
    private val placementProvider: () -> Boolean = { true },
    /** Where `knee_bend`/`torso_lean` are sampled; see [PostureSampling]. */
    private val postureSampling: PostureSampling = PostureSampling.WINDUP,
    /**
     * Camera side right now. Called once per settled stroke at emit time, before
     * [placementProvider], with the stroke's own camera angle (null when unmeasurable), so the
     * provider can re-check the side ([ViewPlacementTracker.onStroke]). Null
     * provider or null view = side camera assumed. Otherwise the stroke's own camera angle must agree
     * with the view (a SIDE stroke without an angle relies on the yaw check alone), BEHIND is never
     * judged, and FRONT_45 / FRONT strokes are judged against the player's own first strokes
     * ([SamePlaceNorm]) instead of the drill's side norm.
     */
    private val viewProvider: ((strokeAngleDeg: Float?) -> CameraView?)? = null,
    /** Keys the drill may cue from FRONT_45 / FRONT (focus chips, user settings). */
    private val cueKeyAllowed: (String) -> Boolean = { true }
) {
    private val rules: List<BaselineRule> = BaselineRuleFactory.applyRangeOverrides(rules, metricBands)

    init {
        require(maxCameraYawDeg <= ViewGeometry.MAX_YAW_DEG) {
            "maxCameraYawDeg must be <= ViewGeometry.MAX_YAW_DEG (${ViewGeometry.MAX_YAW_DEG}°), " +
                "got $maxCameraYawDeg — the 1/cos xScale correction is undefined beyond it"
        }
    }

    /**
     * Optional per-rep observer, fired once per newly-stabilized/emitted stroke
     * (same dedup point as the [SpokenFeedback] emission below), for UI rep
     * counters that need every rep — not just the ones with something to say
     * (a clean rep still increments a counter, even though [SpokenFeedback] may
     * be null/cadence-suppressed for it). Defaults to null so existing callers
     * that never set it see no behavior change (`?.invoke` is a no-op).
     */
    var onRep: ((RepEvent) -> Unit)? = null

    /** Rolling buffer; each [PoseFrame2D] already carries its own real timestampMs. */
    private val frames = mutableListOf<PoseFrame2D>()

    /**
     * End timestamp of the last EMITTED stroke — the dedup watermark. Interval-based, not
     * peak-keyed: after [trim] clips a stroke's start at the buffer edge the detector can
     * re-find a SHIFTED peak for the same stroke (same end), which a peak-timestamp set
     * misses. Each stroke is emitted once. A stroke is a re-detection iff its PEAK is <= this
     * watermark (valley-clamped starts of adjacent strokes may legitimately touch/overlap it).
     */
    private var emittedUntilMs = Long.MIN_VALUE

    /**
     * Max end timestamp of EVERY settled detected stroke, emitted or not. Rejected strokes are
     * re-judged as evidence grows (a stroke dropped by the head-facing fallback early in a session
     * is legitimately accepted once the vote can decide), so this is NOT a general watermark; it
     * only vetoes a LEFT-CLIPPED detection (see [clippedAtLeftEdge]) lying inside it: after [trim] clips a
     * REJECTED recovery swing, the detector re-finds a shifted sub-peak of it that can pass the
     * filters it failed before (2026-11-22b: the 7.00 swing, dx<0, re-appeared as 7.27 with dx>0
     * once the buffer started at 6.8 s and was emitted 3.5 s late).
     */
    private var seenUntilMs = Long.MIN_VALUE

    /** True once [trim] has dropped at least one frame (see [clippedAtLeftEdge]). */
    private var trimmedAny = false


    /** Whole-session direction/banding memory (see [LiveSessionRepEvidence]). */
    private val evidence = LiveSessionRepEvidence()

    /** Own-stroke norms for the camera sides without a side norm; spans the whole session. */
    private val samePlaceNorm = SamePlaceNorm()

    private var latest: List<Keypoint2D>? = null

    companion object {
        /**
         * A rep is emitted only once its end boundary is observed AND this much footage after the
         * end is buffered, so the end valley (valley-clamp against the next stroke) and the
         * follow-through frame sampled there are settled — before the margin, follow-through was
         * read up to 1.1 s early (2026-11-22b).
         */
        const val EMIT_MARGIN_MS = 300L

        /** A stroke starting within this of the (trimmed) buffer start counts as clipped by the trim. */
        const val CLIP_EDGE_MS = 150L
    }

    /** Most recent frame's keypoints, for the overlay. Null before any frame. */
    fun latestSkeleton(): List<Keypoint2D>? = latest

    fun reset() {
        frames.clear()
        emittedUntilMs = Long.MIN_VALUE
        seenUntilMs = Long.MIN_VALUE
        trimmedAny = false
        evidence.reset()
        samePlaceNorm.reset()
        cadence.reset()
        latest = null
    }

    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): List<SpokenFeedback> {
        frames.add(PoseFrame2D(frameIndex = frames.size, timestampMs = timestampMs, keypoints = keypoints))
        latest = keypoints

        if (frames.size < 2) return emptyList()

        val intervalMs = FrameInterval.median(frames)

        val detected = detector.detect(frames, handedness, aspectRatio, intervalMs)

        // Session-level decisions: settle direction evidence from every stroke whose end is
        // observed, THEN filter — a rolling 4 s window alone flips the speed-dominance vote.
        val latestTs = frames.last().timestampMs
        fun settled(s: Stroke2D) =
            s.endFrame < frames.lastIndex && latestTs >= frames[s.endFrame].timestampMs + EMIT_MARGIN_MS
        for (s in detected) {
            if (!settled(s) || clippedAtLeftEdge(s)) continue
            val dx = ForwardStrokeFilter.strokeDx(s, frames, handedness, AngleCalculations2D.DEFAULT_MIN_SCORE)
                ?: continue
            val rise = ForwardStrokeFilter.strokeRise(s, frames, handedness, AngleCalculations2D.DEFAULT_MIN_SCORE, aspectRatio)
            evidence.recordDirection(frames[s.peakFrame].timestampMs, dx, s.peakSpeed, rise)
        }
        val directed = ForwardStrokeFilter.filter(
            detected, frames, handedness, sessionFacing = evidence.facing(), xScale = aspectRatio
        )
        for (s in directed) {
            if (!settled(s) || clippedAtLeftEdge(s)) continue
            evidence.recordForward(frames[s.peakFrame].timestampMs, s.peakSpeed)
        }
        val strokes = LocomotionFilter.filterStationary(
            RepFilter.filter(directed, evidence.bandReference()), frames, aspectRatio, hipTravelMaxTorso
        )

        val feedback = mutableListOf<SpokenFeedback>()
        var minNeededIndex = frames.size // nothing pending by default
        for (stroke in strokes) {
            val stabilized = settled(stroke)
            val startTs = frames[stroke.startFrame].timestampMs
            val peakTs = frames[stroke.peakFrame].timestampMs
            if (stabilized && (peakTs <= emittedUntilMs || (clippedAtLeftEdge(stroke) && peakTs <= seenUntilMs))) {
                // Peak lies inside an already-emitted stroke: a re-detection (shifted peak /
                // trim-clipped start). A genuinely new stroke peaks after the previous end even
                // when its valley-clamped start overlaps that end.
                continue
            }
            if (stabilized) {
                val angle = viewProvider?.let {
                    CameraViewEstimator.estimateForStroke(frames, stroke, aspectRatio, handedness)
                }
                val view = viewProvider?.invoke(angle)
                val (rep, learning) = judge(stroke, view, angle, intervalMs)
                val atMs = frames[stroke.endFrame].timestampMs
                // Mark processed exactly once, whether or not feedback is spoken, so
                // cadence.offer fires once per rep — matching the batch analyzer.
                emittedUntilMs = maxOf(emittedUntilMs, atMs)
                onRep?.invoke(
                    RepEvent(
                        atMs = atMs,
                        startMs = startTs,
                        peakMs = peakTs,
                        cueCount = rep.cues.size,
                        placementOk = rep.placementOk,
                        startKeypoints = frames[stroke.startFrame].keypoints,
                        endKeypoints = frames[stroke.endFrame].keypoints,
                        windupKeypoints = frames[
                            StrokeKeyFrames.windupFrame(stroke, frames, handedness, AngleCalculations2D.DEFAULT_MIN_SCORE)
                        ].keypoints,
                        metrics = rep.metrics,
                        cues = rep.cues,
                        generatedCues = rep.cues.filter(cueFilter),
                        cameraView = view,
                        learning = learning
                    )
                )
                // A learning stroke says nothing and leaves the cadence untouched.
                val spoken = if (learning != null) null else DrillRepProcessor.emitRepFeedback(
                    rep, atMs, cadence, lang, cuesForCadence = rep.cues.filter(cueFilter)
                )
                if (spoken != null) feedback += spoken
            } else if (!stabilized) {
                // Still forming: never trim past this stroke's frames.
                if (stroke.startFrame < minNeededIndex) minNeededIndex = stroke.startFrame
            }
        }

        for (s in detected) if (settled(s)) seenUntilMs = maxOf(seenUntilMs, frames[s.endFrame].timestampMs)

        trim(minNeededIndex)

        return feedback
    }

    /** Metrics and cues of one settled stroke with camera angle [angle], seen from [view]. */
    private fun judge(
        stroke: Stroke2D,
        view: CameraView?,
        angle: Float?,
        intervalMs: Long
    ): Pair<RepAnalysis, SamePlaceNorm.Result.Learning?> {
        fun sideRep() = DrillRepProcessor.computeRep(
            frames = frames,
            stroke = stroke,
            aspectRatio = aspectRatio,
            intervalMs = intervalMs,
            handedness = handedness,
            baseline = baseline,
            rules = rules,
            cameraYawOverride = cameraYawDeg,
            maxCameraYawDeg = maxCameraYawDeg,
            postureSampling = postureSampling
        )
        fun excluded() = sideRep().copy(placementOk = false, cues = emptyList()) to null

        // A side stroke with none of the drill's metrics measured is not judged: no praise, not clean.
        fun judgedSideRep(): Pair<RepAnalysis, SamePlaceNorm.Result.Learning?> {
            val rep = sideRep()
            // Rhythm rules are keyed by phase name, not by a metric, so they do not count here.
            val wanted = rules.map { it.metricKey }.filter { it in DrillMetrics.ALL_KEYS && cueKeyAllowed(it) }
            val unmeasured = wanted.isNotEmpty() && wanted.none { it in rep.metrics }
            return (if (unmeasured) rep.copy(placementOk = false, cues = emptyList()) else rep) to null
        }

        if (!placementProvider()) return excluded()
        // Without a stroke angle a side rep still has its own yaw check.
        if (view == null || (view == CameraView.SIDE && angle == null)) return judgedSideRep()
        if (angle == null || view == CameraView.BEHIND || !CameraViewEstimator.isConsistent(angle, view)) {
            return excluded()
        }
        if (view == CameraView.SIDE) return judgedSideRep()
        if (!ViewCuePolicy.hasCues(view, cueKeyAllowed)) return excluded()

        // No yaw correction and no drill norm from here: plain aspect, whole-stroke posture.
        val rules = ViewCuePolicy.samePlaceRules(view)
        val metrics = (
            StrokeMetrics.compute(
                frames, stroke, handedness, aspectRatio, intervalMs,
                postureSampling = PostureSampling.WHOLE_STROKE
            ) + HandHeightMetrics.compute(frames, stroke, handedness, aspectRatio)
            ).filterKeys { it in rules && cueKeyAllowed(it) }
        val result = samePlaceNorm.offer(view, angle, metrics)
        val cues = (result as? SamePlaceNorm.Result.Judged)?.cues.orEmpty()
        // A stroke with nothing measured is not judged: no praise, not counted as clean.
        val rep = RepAnalysis(
            stroke, metrics, cues, cameraYawDeg = null,
            placementOk = result != SamePlaceNorm.Result.Unmeasured
        )
        return rep to result as? SamePlaceNorm.Result.Learning
    }

    /**
     * The stroke starts within [CLIP_EDGE_MS] of the buffer's first frame AFTER a left trim has
     * happened: its start (and so its peak, direction and speed) is an artefact of where [trim]
     * cut, not a property of the movement. Never true before the first trim, so the first strokes
     * of a session are unaffected.
     */
    private fun clippedAtLeftEdge(s: Stroke2D): Boolean =
        trimmedAny && frames[s.startFrame].timestampMs - frames[0].timestampMs < CLIP_EDGE_MS

    /** Drops frames older than [bufferMs] relative to the latest timestamp, but never
     *  past [minNeededIndex] (the earliest frame any un-emitted/not-yet-stabilized
     *  stroke still needs), keeping [frames] index-aligned (frameIndex is rewritten). */
    private fun trim(minNeededIndex: Int) {
        val latestTs = frames.last().timestampMs
        val cutoffTs = latestTs - bufferMs
        var dropCount = 0
        while (dropCount < frames.size &&
            dropCount < minNeededIndex &&
            frames[dropCount].timestampMs < cutoffTs
        ) {
            dropCount++
        }
        if (dropCount == 0) return
        trimmedAny = true
        repeat(dropCount) { frames.removeAt(0) }
        for (i in frames.indices) {
            frames[i] = frames[i].copy(frameIndex = i)
        }
    }
}

/**
 * Fired once per rep [LiveDrillSession] emits (whether or not it produced
 * spoken feedback), for UI rep counters that need to tally every completed
 * rep rather than only the ones with a cue to speak.
 *
 * [startKeypoints]/[endKeypoints] are the raw COCO-17 frames at the stroke's start/end
 * indices (from the same [PoseFrame2D] buffer the rep was detected in) — every rep
 * carries them, clean or flagged, so the UI can render a start/end skeleton pair even
 * for reps with nothing to say. [metrics]/[cues] mirror the [RepAnalysis] this event was
 * built from, for diagnostics.
 */
public data class RepEvent(
    val atMs: Long,
    /** Timestamp of the stroke's first frame (valley-clamped; may touch/overlap the previous rep's end). */
    val startMs: Long,
    /** Timestamp of the stroke's wrist-speed peak; always > the previous emitted rep's [atMs]. */
    val peakMs: Long,
    val cueCount: Int,
    val placementOk: Boolean,
    val startKeypoints: List<Keypoint2D> = emptyList(),
    val endKeypoints: List<Keypoint2D> = emptyList(),
    /** Backswing-apex pose ([StrokeKeyFrames.windupFrame]) — what the snapshot's "start" slot shows.
     *  [startKeypoints] is the valley frame (= previous drive's follow-through), kept for compatibility. */
    val windupKeypoints: List<Keypoint2D> = emptyList(),
    val metrics: Map<String, Double> = emptyMap(),
    val cues: List<FeedbackCue> = emptyList(),
    /** [cues] after the caller's chip filter, before cadence — the input to [classify]. */
    val generatedCues: List<FeedbackCue> = emptyList(),
    /** Camera side the rep was judged from; null without a view provider or before a verdict. */
    val cameraView: CameraView? = null,
    /** Set when the rep was only used to learn the own-stroke norm and was not judged. */
    val learning: SamePlaceNorm.Result.Learning? = null
)
