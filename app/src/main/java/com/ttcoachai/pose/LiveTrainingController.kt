package com.ttcoachai.pose

// LiveTrainingController.kt
//
// Encapsulates the RTMPose live-drill path for the MAIN training screen
// (TrainingActivity), so the Activity itself stays thin. This is the
// "production" sibling of LiveDrillActivity (the debug-only dev tool) —
// same backend/processor/CameraX wiring, but:
//   - runs inside a container the caller owns (no dedicated layout/Activity)
//   - always FEEDBACK mode against an already-calibrated baseline (no
//     in-screen calibration flow)
//   - speaks via PresetVoiceController (recorded clips + TTS fallback), not
//     the plain-TTS DrillTtsController
//   - bridges LiveDrillSession output into TrainingStateManager so the
//     existing stats/UI/session-save plumbing keeps working unchanged.
//
// Freeze discipline: does not call into PoseAnalysisProcessor, CameraFragment,
// PoseLandmarkerProcessor, or CalibrationStateManager. This is a parallel path.

import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ttcoachai.LocaleHelper
import com.ttcoachai.managers.SettingsManager
import com.ttcoachai.managers.TrainingStateManager
import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.analysis.BaselineRule
import com.ttcoachai.shared.analysis.BaselineRuleFactory
import com.ttcoachai.shared.drill.CadenceMode
import com.ttcoachai.shared.drill.RepState
import com.ttcoachai.shared.drill.DrillMetrics
import com.ttcoachai.shared.drill.ViewCuePolicy
import com.ttcoachai.shared.drill.ViewPlacementTracker
import com.ttcoachai.shared.drill.ViewStatus
import com.ttcoachai.shared.drill.classify
import com.ttcoachai.shared.drill.PostureSampling
import com.ttcoachai.shared.drill.FeedbackCadencePolicy
import com.ttcoachai.R
import com.ttcoachai.shared.drill.FeedbackLang
import com.ttcoachai.shared.drill.LegsNotSeenTracker
import com.ttcoachai.shared.drill.LiveDrillSession
import com.ttcoachai.shared.drill.LocomotionFilter
import com.ttcoachai.shared.drill.RepEvent
import com.ttcoachai.shared.drill.SpokenFeedback
import com.ttcoachai.shared.models.AnalysisResult
import com.ttcoachai.shared.models.CorrectionType
import com.ttcoachai.shared.models.FeedbackItem
import com.ttcoachai.shared.models.Handedness
import com.ttcoachai.shared.models.PersonalBaseline
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns the whole RTMPose live path for [com.ttcoachai.TrainingActivity]: builds the
 * preview + skeleton overlay, binds CameraX, runs the [PoseBackendFactory]-resolved backend
 * through [LivePoseFrameProcessor], drives a [LiveDrillSession] against [baseline], speaks
 * feedback via [PresetVoiceController], and bridges rep/feedback events into
 * [stateManager] so existing stats/session-save code needs no changes.
 *
 * [start] returns false (and logs) if the RTMPose backend fails to construct — the
 * caller is expected to fall back to the legacy MediaPipe pipeline in that case.
 */
class LiveTrainingController(
    private val activity: FragmentActivity,
    private val container: ViewGroup,
    private val stateManager: TrainingStateManager,
    private val settingsManager: SettingsManager,
    private val baseline: PersonalBaseline,
    /** Starting rule set BEFORE metricBands overlay (see LiveDrillSession.metricBands kdoc) —
     *  defaults to today's exact behavior (baseline-derived consistency rules). Task H passes
     *  emptyList() explicitly for "standard" reference mode so ONLY the drill's configured
     *  bands produce cues. */
    private val rules: List<BaselineRule> = BaselineRuleFactory.defaultRules(baseline),
    /** Locomotion gate tolerance in torso-lengths (LiveDrillSession/LocomotionFilter). Task H
     *  passes ForehandDriveGeneral.MOVEMENT_TOLERANT_HIP_TRAVEL for the General movement
     *  profile, the default otherwise. */
    private val hipTravelMaxTorso: Float = LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO,
    /** Where `knee_bend`/`torso_lean` are sampled, from the drill's movement profile; forwarded to
     *  [LiveDrillSession]. The default is the wind-up key frame. */
    private val postureSampling: PostureSampling = PostureSampling.WINDUP,
    private val onUiUpdate: () -> Unit,
    /**
     * Explicit min..max bands (e.g. custom-drill editor "knees · strike" target, decoded by
     * [com.ttcoachai.util.PerPhaseTargetsCodec] in [com.ttcoachai.TrainingActivity]) that
     * override the baseline consistency rule for the given metric key in [LiveDrillSession].
     * Empty (default) reproduces the exact pre-existing baseline-only behavior.
     */
    private val metricBands: Map<String, ClosedRange<Double>> = emptyMap(),
    /** Keys the drill may cue from a 45-degree or front camera (focus chips); see
     *  [LiveDrillSession]. */
    private val cueKeyAllowed: (String) -> Boolean = { true },
) {
    /** Callbacks for the activity UI. Always invoked on the UI thread. */
    interface PlacementListener {
        /** Fired when the found camera side, or whether it gives cues, changes (also before the
         *  gate opens and after STARTED, for the mid-session banner). */
        fun onViewChanged(status: ViewStatus)

        /** A stroke was used to learn the own-stroke norm; [collected] == [needed] means done. */
        fun onLearningProgress(collected: Int, needed: Int)

        /** The "legs are not in the picture" state changed. */
        fun onLegsChanged()

        /** Fired exactly once, when the start gate opens (usable view held, or [bypass]). The
         *  activity starts the session timer / TrainingStateManager here. */
        fun onGateStarted()
    }

    companion object {
        private const val TAG = "LiveTrainingCtrl"

        /**
         * Maps a [com.ttcoachai.shared.drill.FeedbackCue.metricKey] (or null, for positive
         * reinforcement) onto [CorrectionType] buckets for the live-feedback list/chips UI.
         * Each RTM metric now has a dedicated 1:1 mapping after Task 8 introduced dedicated
         * CorrectionType buckets (ELBOW_BEND, POSTURE, FOLLOW_THROUGH, STROKE_SPEED) to match
         * the derived metrics and distinct coaching feedback per-metric. Unmapped keys
         * (including the dropped shoulder_tilt and the retired elbow_angle, no longer coached) fall to GENERAL.
         */
        internal fun mapMetricToCorrectionType(metricKey: String?): CorrectionType = when (metricKey) {
            null -> CorrectionType.GENERAL
            "elbow_work" -> CorrectionType.ELBOW_BEND                 // elbow closing wind-up -> finish
            "elbow_windup" -> CorrectionType.ELBOW_WINDUP             // elbow angle at wind-up
            "shoulder_angle" -> CorrectionType.ELBOW_POSITION         // upper-arm vs torso (hip-shoulder-elbow)
            "torso_lean" -> CorrectionType.POSTURE                    // spine vs vertical
            "knee_bend" -> CorrectionType.KNEE_BEND
            "follow_through_angle_2d" -> CorrectionType.FOLLOW_THROUGH
            "stroke_speed" -> CorrectionType.STROKE_SPEED
            "coil_ratio" -> CorrectionType.BODY_ROTATION             // trunk-coil proxy (qualitative)
            DrillMetrics.METRIC_FINISH_HEIGHT -> CorrectionType.FOLLOW_THROUGH  // hand at finish
            DrillMetrics.METRIC_START_HEIGHT -> CorrectionType.ELBOW_WINDUP     // hand before stroke
            else -> CorrectionType.GENERAL                            // incl. dropped shoulder_tilt
        }

        /**
         * Synthesizes a minimal [AnalysisResult] for one completed rep so
         * [TrainingStateManager]-backed stats keep working. The score is the rep's
         * [classify] verdict (single definition for accuracy/clean-error/chart):
         * 100f CLEAN, 0f FLAGGED, and `null` for EXCLUDED (stroke not clearly visible) — an
         * excluded rep is NOT scored, so it never enters any accuracy denominator
         * (callers count it via [TrainingStateManager.addExcludedRep]). A learning rep is
         * `null` too, but is not counted as excluded (see [RepEvent.learning]). Seam choice:
         * [AnalysisResult] is a legacy shared model used by frozen code, so no "excluded"
         * field is added; exclusion is expressed by absence from the scored list.
         */
        internal fun synthesizeAnalysisResult(rep: RepEvent): AnalysisResult? {
            val score = when (classify(rep.placementOk, rep.generatedCues, rep.learning != null)) {
                RepState.EXCLUDED -> return null
                RepState.CLEAN -> 100f
                RepState.FLAGGED -> 0f
            }
            return AnalysisResult(timestamp = rep.atMs, overallScore = score)
        }
    }

    private var previewView: PreviewView? = null
    private var overlayView: Coco17OverlayView? = null

    private var backend: PoseBackend? = null
    private var processor: LivePoseFrameProcessor? = null
    private var voiceController: PresetVoiceController? = null
    private var session: LiveDrillSession? = null

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var analysisExecutor: ExecutorService? = null

    /** Analysis-frame aspect ratio (rotated width/height), captured from the first
     *  analyzed frame. [session] is created lazily on the first frame using this value —
     *  see class doc on why (LiveDrillSession needs one fixed aspectRatio for its lifetime,
     *  and CameraX only tells us the real rotated size once frames start flowing). */
    @Volatile private var aspectRatio: Float = 3f / 4f

    private var sessionCreated = false

    /** Set by the activity before/after [start]; all callbacks run on the UI thread. */
    var placementListener: PlacementListener? = null

    private val guide = ViewGuide(drillHasCues = ::viewHasCues)
    private val legsTracker = LegsNotSeenTracker()
    @Volatile private var released = false

    // Camera side + start gate. Touched ONLY on the UI thread (frames are hopped via
    // runOnUiThread in the processor callback; [bypass] is a UI-thread entry point), so it
    // needs no locking.
    private var tracker: ViewPlacementTracker? = null
    private var trackerAspectRatio: Float = 0f
    /** Last status sent to the listener, with its [hasNoCues] value. */
    private var lastNotifiedView: Pair<ViewStatus, Boolean>? = null
    private var lastFrameTimestampMs = 0L
    /** A prompt was spoken for the current stroke, so its cue must not cut it off. */
    private var promptSpokenOnRep = false
    private var gateStartNotified = false

    /** True once the start gate has opened (never goes back to false). */
    val isGateStarted: Boolean get() = tracker?.isStarted == true

    /** Latest found camera side (UNKNOWN before the first verdict). */
    val viewStatus: ViewStatus get() = tracker?.status ?: ViewStatus.UNKNOWN

    /** True when nothing can be cued from [status] with this drill. */
    fun hasNoCues(status: ViewStatus): Boolean = guide.hasNoCues(status)

    /** What the mid-session banner should say now, or null to hide it. */
    internal val banner: ViewGuide.Banner? get() = guide.banner(viewStatus)

    /** Forgets the legs-out-of-picture state; called when training is reset. */
    fun resetLegsHint() {
        legsTracker.reset()
        guide.resetLegs()
    }

    /** The drill has something to say about the knees and the player has not muted it. */
    private fun kneeWanted(): Boolean {
        val knee = DrillMetrics.METRIC_KNEE_BEND
        return (knee in metricBands || rules.any { it.metricKey == knee }) &&
            cueKeyAllowed(knee) &&
            settingsManager.isCorrectionTypeEnabled(CorrectionType.KNEE_BEND)
    }

    /** "Start anyway": opens the gate immediately. UI thread only. */
    fun bypass() {
        ensureTracker().bypass()
        notifyGateStartedOnce()
    }

    private fun notifyGateStartedOnce() {
        if (gateStartNotified) return
        gateStartNotified = true
        placementListener?.onGateStarted()
    }

    /** Tracker sized to the SAME aspectRatio the session gets; recreated if the frame ratio
     *  changes, keeping an already open gate open. */
    private fun ensureTracker(): ViewPlacementTracker {
        val current = tracker
        if (current != null && trackerAspectRatio == aspectRatio) return current
        val fresh = ViewPlacementTracker(aspectRatio, handedness, hasCues = ::viewHasCues)
        if (current?.isStarted == true) fresh.bypass()
        tracker = fresh
        trackerAspectRatio = aspectRatio
        return fresh
    }

    /** False when the Settings toggle of the metric's correction type is off. GENERAL always passes. */
    private fun isChipOn(metricKey: String?): Boolean {
        val type = mapMetricToCorrectionType(metricKey)
        return type == CorrectionType.GENERAL || settingsManager.isCorrectionTypeEnabled(type)
    }

    /** Whether anything can be cued from [view] with the drill's keys and the chips as they are now. */
    private fun viewHasCues(view: CameraView): Boolean =
        ViewCuePolicy.hasCues(view) { key -> cueKeyAllowed(key) && isChipOn(key) }

    private var poseRecorder: PoseSessionRecorder? = null
    private var poseRecordingStarted = false

    /**
     * Single latch guarding [PoseSessionRecorder]'s finish/abort lifecycle contract (its KDoc:
     * finish/abort must never run concurrently). [finishRecording] (normal save path, on the
     * main thread inside the cloud-save callback) and [abortRecording] (discard path, short-save
     * path, and the [release] safety net in onDestroy) can otherwise race — e.g. onDestroy firing
     * right after a successful save kicks off finishRecording. Whichever call wins the atomic
     * compareAndSet actually touches [poseRecorder]; the loser is a no-op.
     */
    private val finalizationClaimed = AtomicBoolean(false)
    @Volatile private var frameWidth: Int = 0
    @Volatile private var frameHeight: Int = 0

    /**
     * Builds the preview + overlay, constructs the RTMPose backend, and binds CameraX.
     * Returns true on success. Returns false (after logging) if the backend fails to
     * construct — the caller should fall back to the legacy pipeline; [start] leaves
     * nothing attached to [container] in that case.
     */
    fun start(): Boolean {
        val variant = settingsManager.getPoseBackendVariant()
        val activeBackend = try {
            PoseBackendFactory.create(activity, variant)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to construct pose backend", e)
            return false
        }
        backend = activeBackend

        val preview = PreviewView(activity)
        val overlay = Coco17OverlayView(activity)
        container.addView(preview, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        container.addView(overlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        previewView = preview
        overlayView = overlay

        processor = LivePoseFrameProcessor(activeBackend, mirror = false) { keypoints, timestampMs ->
            activity.runOnUiThread { onPoseResult(keypoints, timestampMs) }
        }

        val lang = coachLang()
        handedness = settingsManager.playingHandedness()

        val voice = PresetVoiceController(activity, settingsManager.getVoiceStyleId(), lang) { text ->
            // On-screen text channel — feedback is already bridged into stateManager's
            // feedback history below; PresetVoiceController's onScreen callback has no
            // dedicated surface in this screen, so this is intentionally a no-op beyond
            // what addFeedback/addFeedbackItems already provide.
        }
        voice.init()
        voice.setMuted(!settingsManager.isAudioFeedbackEnabled())
        voiceController = voice

        if (settingsManager.isPoseUploadEnabled()) {
            poseRecorder = PoseSessionRecorder(PoseSessionRecorder.cacheDir(activity), variant.modelLabel())
        }

        analysisExecutor = Executors.newSingleThreadExecutor()
        startCamera()

        return true
    }

    /** Tells the listener about a new view status; a frame, a settled stroke or a chip toggle
     *  can change what it shows. */
    private fun notifyViewIfChanged() {
        val status = viewStatus
        val current = status to hasNoCues(status)
        if (current == lastNotifiedView) return
        lastNotifiedView = current
        placementListener?.onViewChanged(status)
    }

    /** Spoken camera prompts (see [ViewGuide]): only after the gate STARTED (the pre-gate
     *  panel is enough) and only while training is active — not while paused, with the
     *  end-session sheet open or after stop. UI thread only. */
    private fun maybeSpeakViewPrompt(status: ViewStatus, timestampMs: Long): Boolean {
        val voice = voiceController ?: return false
        val prompt = guide.nextPrompt(
            status,
            trainingActive = isGateStarted && stateManager.isTrainingActive,
            voiceBusy = voice.isBusy(),
            nowMs = timestampMs
        ) ?: return false
        val textRes = when (prompt) {
            ViewGuide.Prompt.NO_CUES -> R.string.placement_spoken_behind
            ViewGuide.Prompt.NO_DRILL_CUES -> R.string.placement_view_no_drill_cues
            ViewGuide.Prompt.LEARN -> R.string.placement_spoken_learn
            ViewGuide.Prompt.READY -> R.string.placement_spoken_ready
            ViewGuide.Prompt.LEGS_NOT_SEEN -> R.string.placement_legs_not_seen
        }
        val code = if (coachLang() == FeedbackLang.UA) "uk" else "en"
        val cfg = android.content.res.Configuration(activity.resources.configuration)
        cfg.setLocale(java.util.Locale(code))
        voice.speakText(activity.createConfigurationContext(cfg).getString(textRes))
        return true
    }

    private fun coachLang(): FeedbackLang {
        val coachCode = settingsManager.getCoachLanguage()
        val code = if (coachCode.isNotBlank()) coachCode else LocaleHelper.getSavedLanguage(activity)
        return if (code == "uk") FeedbackLang.UA else FeedbackLang.EN
    }

    // Read once at start() from the single playing-hand setting (SettingsManager.playingHandedness).
    private var handedness: Handedness = Handedness.RIGHT

    // MARK: - CameraX (copied technique from LiveDrillActivity.bindCameraUseCases)

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(activity)
        cameraProviderFuture.addListener(
            {
                cameraProvider = cameraProviderFuture.get()
                bindCameraUseCases()
            },
            ContextCompat.getMainExecutor(activity)
        )
    }

    private fun bindCameraUseCases() {
        val provider = cameraProvider ?: return
        val preview = previewView ?: return
        val executor = analysisExecutor ?: return
        val rotation = preview.display?.rotation ?: android.view.Surface.ROTATION_0

        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

        val previewUseCase = Preview.Builder()
            .setTargetAspectRatio(AspectRatio.RATIO_4_3)
            .setTargetRotation(rotation)
            .build()
            .also { it.setSurfaceProvider(preview.surfaceProvider) }

        val imageAnalyzer = ImageAnalysis.Builder()
            .setTargetAspectRatio(AspectRatio.RATIO_4_3)
            .setTargetRotation(rotation)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also {
                it.setAnalyzer(executor) { imageProxy ->
                    val rot = imageProxy.imageInfo.rotationDegrees
                    val rotatedWidth = if (rot % 180 != 0) imageProxy.height else imageProxy.width
                    val rotatedHeight = if (rot % 180 != 0) imageProxy.width else imageProxy.height
                    if (rotatedHeight > 0) {
                        aspectRatio = rotatedWidth.toFloat() / rotatedHeight.toFloat()
                        frameWidth = rotatedWidth
                        frameHeight = rotatedHeight
                    }
                    processor?.analyze(imageProxy) ?: imageProxy.close()
                }
            }

        // This controller uses its own ProcessCameraProvider instance and the legacy
        // CameraFragment is never attached while RTMPose mode is active (TrainingMediaManager
        // skips camera setup in this mode), so unbindAll() here cannot steal the legacy
        // pipeline's use cases.
        provider.unbindAll()
        try {
            camera = provider.bindToLifecycle(activity, cameraSelector, previewUseCase, imageAnalyzer)
        } catch (e: Exception) {
            Log.e(TAG, "CameraX bind failed", e)
        }
    }

    // MARK: - Frame dispatch (UI thread — runOnUiThread hop happens in the processor callback above)

    private fun onPoseResult(keypoints: List<com.ttcoachai.shared.models.Keypoint2D>, timestampMs: Long) {
        // A runOnUiThread frame queued before release() can land after it: ignore it.
        if (released) return
        overlayView?.setKeypoints(keypoints)

        // Pre-gate and mid-session: every frame feeds the camera-side tracker; nothing below
        // (session, pose recorder, stats) sees frames until the start gate opens.
        val status = ensureTracker().onFrame(keypoints, timestampMs)
        lastFrameTimestampMs = timestampMs
        notifyViewIfChanged()
        if (isGateStarted) notifyGateStartedOnce()
        maybeSpeakViewPrompt(status, timestampMs)
        if (!isGateStarted) return

        if (!stateManager.isTrainingActive) return

        poseRecorder?.let { recorder ->
            if (!poseRecordingStarted) {
                recorder.start(frameWidth, frameHeight)
                poseRecordingStarted = true
            }
            recorder.onFrame(keypoints, timestampMs)
        }

        val activeSession = ensureSession()
        promptSpokenOnRep = false
        val feedback: List<SpokenFeedback> = activeSession.onFrame(keypoints, timestampMs)
        for (item in feedback) {
            val isPositive = item.cue == null
            val type = mapMetricToCorrectionType(item.cue?.metricKey)
            // Positive reinforcement and GENERAL cues always pass; everything else is gated
            // live on the per-type Settings toggle so a disabled correction type produces no
            // voice cue, no on-screen text, and no feedback-list/count entry.
            val allowed = isPositive || type == CorrectionType.GENERAL || settingsManager.isCorrectionTypeEnabled(type)
            if (!allowed) {
                Log.d(TAG, "SUPPRESSED metricKey=${item.cue?.metricKey} type=$type reason=type-disabled")
                continue
            }
            Log.i(TAG, "SPOKEN metricKey=${item.cue?.metricKey ?: "positive"} type=$type voice=${item.voice}")

            if (item.voice && !promptSpokenOnRep) {
                voiceController?.speak(item)
            } else {
                // showOnly() is a no-op on this screen: voiceController was constructed above
                // with an intentionally empty onScreen lambda, so this call puts nothing on
                // screen. The text this item carries reaches the UI unconditionally via the
                // stateManager.addFeedback/addFeedbackItems calls below, not through this call.
                voiceController?.showOnly(item)
                Log.d(TAG, "SKIPPED-VOICE metricKey=${item.cue?.metricKey ?: "positive"} reason=voice-busy-or-prompt")
            }
            stateManager.addFeedback(item.message)
            stateManager.addFeedbackItems(
                listOf(
                    FeedbackItem(
                        message = item.message,
                        type = type,
                        isPositive = isPositive
                    )
                )
            )
            // Marks the type on the rep this feedback item belongs to. Safe ordering: onFrame
            // fires onRep (which records the rep's capture) synchronously before returning this
            // feedback list, and both run on the UI thread — so the capture for THIS stroke is
            // already in stateManager by the time we get here.
            if (!isPositive) {
                stateManager.flagLatestRepPose(type)
            }
        }
    }

    /** Creates [session] on first use, with the aspectRatio captured from analyzed frames
     *  so far (defaults to 3/4 like [LiveDrillActivity] until the first frame arrives). */
    private fun ensureSession(): LiveDrillSession {
        var current = session
        if (current == null || !sessionCreated) {
            current = LiveDrillSession(
                baseline = baseline,
                aspectRatio = aspectRatio,
                rules = rules,
                handedness = handedness,
                lang = coachLang(),
                // Mode is read live via modeProvider (never captured), so a mid-drill flip of
                // the Annoying segment in the pause menu takes effect on the next rep — same
                // treatment as the cueFilter lambda below for correction chips.
                cadence = FeedbackCadencePolicy(
                    modeProvider = {
                        if (settingsManager.isEveryStrokeCadence()) CadenceMode.EVERY_STROKE else CadenceMode.INTERVAL
                    },
                    isVoiceBusy = { voiceController?.isBusy() == true }
                ),
                // Mid-session guard: UNKNOWN (brief dropout) stays allowed; BEHIND, or a view
                // with no cues (see viewHasCues), mutes cues and marks the rep excluded.
                placementProvider = { ensureTracker().allowsFeedback },
                // Live path must NOT pin yaw — pinning disabled the placement gate (smoke 2026-11-22)
                hipTravelMaxTorso = hipTravelMaxTorso,
                postureSampling = postureSampling,
                metricBands = metricBands,
                viewProvider = { angle -> ensureTracker().onStroke(angle) },
                cueKeyAllowed = cueKeyAllowed,
                // Mute disabled correction-type chips BEFORE cadence selection (read live,
                // not captured — the user can toggle chips from the pause panel mid-session)
                // so a disabled type can no longer win the cadence race and burn the window
                // for every other cue on the rep. GENERAL always passes, matching the
                // existing post-cadence `allowed` check in onPoseResult below.
                cueFilter = { cue -> isChipOn(cue.metricKey) }
            )
            logBaselineOnce()
            // onRep fires synchronously inside onFrame, which we only ever call from the UI
            // thread (see the runOnUiThread hop in the processor callback in start()) — no
            // extra thread marshalling needed here.
            current.onRep = { rep ->
                logRep(rep)
                // The stroke itself can have confirmed another camera side.
                notifyViewIfChanged()
                val legsWereNotSeen = legsTracker.legsNotSeen
                val legsNotSeen = legsTracker.onRep(rep, kneeWanted())
                guide.onLegs(legsNotSeen)
                val learning = rep.learning
                val view = rep.cameraView
                if (learning != null && view != null) {
                    // Not scored, not excluded, no carousel capture: only reports progress.
                    guide.onLearningRep(view, learning.collected, learning.needed)
                    placementListener?.onLearningProgress(learning.collected, learning.needed)
                } else {
                    recordJudgedRep(rep)
                }
                if (legsNotSeen != legsWereNotSeen) placementListener?.onLegsChanged()
            }
            session = current
            sessionCreated = true
        }
        return current
    }

    private fun recordJudgedRep(rep: RepEvent) {
        val scored = synthesizeAnalysisResult(rep)
        val view = rep.cameraView
        if (scored == null) {
            guide.onExcludedRep(viewStatus)
            // EXCLUDED: not scored, no carousel/strip capture; tallied separately.
            stateManager.addExcludedRep()
        } else {
            stateManager.addAnalysisResult(scored)
            stateManager.addRepPoses(
                rep.atMs,
                // "start" slot = wind-up apex; the valley start equals the previous drive's finish.
                rep.windupKeypoints.ifEmpty { rep.startKeypoints }, rep.endKeypoints,
                generatedTypes = rep.generatedCues.map { mapMetricToCorrectionType(it.metricKey) }.toSet(),
                verdict = classify(rep.placementOk, rep.generatedCues),
                cameraView = view
            )
            if (view != null) guide.onJudgedRep(view)
            // Said now, ahead of this stroke's cue (spoken after onFrame returns).
            promptSpokenOnRep = maybeSpeakViewPrompt(viewStatus, lastFrameTimestampMs)
        }
        onUiUpdate()
    }

    // MARK: - Diagnostics (see task: never hearing knee-bend cue — no behavior change,
    // logging only). Filter with `adb logcat -s LiveTrainingCtrl`.

    /** Logged once when [session] is created: reveals a baseline missing `knee_bend`
     *  (or any other metric) outright — the #1 candidate for "cue never fires". */
    private fun logBaselineOnce() {
        val stats = baseline.metricStats.entries.joinToString(", ") { (key, s) ->
            "$key(mean=${round1(s.mean)},std=${round1(s.std)})"
        }
        val bands = if (metricBands.isEmpty()) {
            "none"
        } else {
            metricBands.entries.joinToString(", ") { (key, range) ->
                "$key=[${round1(range.start)}..${round1(range.endInclusive)}]"
            }
        }
        Log.i(
            TAG,
            "BASELINE handedness=$handedness repCount=${baseline.repCount} " +
                "qualityScore=${round1(baseline.qualityScore)} metricStats={$stats} metricBands={$bands}"
        )
    }

    /** Logged once per completed rep: metrics + cues actually derived for it, regardless
     *  of cadence suppression downstream — lets us tell "no cue generated" (baseline/rule
     *  gap) apart from "cue generated but not spoken" (cadence policy). */
    private fun logRep(rep: RepEvent) {
        val metrics = rep.metrics.entries.joinToString(", ") { (key, value) -> "$key=${round1(value)}" }
        val cues = rep.cues.sortedByDescending { it.severity }
            .joinToString(", ") { "${it.metricKey}:${it.direction}:${round1(it.severity)}" }
        Log.d(
            TAG,
            "REP atMs=${rep.atMs} view=${rep.cameraView} learning=${rep.learning?.collected} " +
                "placementOk=${rep.placementOk} cueCount=${rep.cueCount} " +
                "metrics={$metrics} cues=[$cues]"
        )
    }

    private fun round1(value: Double): Double = kotlin.math.round(value * 10.0) / 10.0
    private fun round1(value: Float): Double = round1(value.toDouble())

    // MARK: - Teardown

    fun stop() {
        cameraProvider?.unbindAll()
        cameraProvider = null
        camera = null
    }

    /** Finalizes the pose recording (if pose upload is enabled and recording started) and
     *  returns the resulting gzip file, or null if nothing was recorded — or if [abortRecording]
     *  (or a prior call to this method) already claimed finalization, see [finalizationClaimed]. */
    suspend fun finishRecording(): File? {
        if (!finalizationClaimed.compareAndSet(false, true)) return null
        return poseRecorder?.finish()
    }

    /** Aborts and deletes any in-progress pose recording (session discarded). No-op if pose
     *  upload is disabled, recording never started, or [finishRecording] (or a prior call to
     *  this method) already claimed finalization, see [finalizationClaimed]. */
    fun abortRecording() {
        if (!finalizationClaimed.compareAndSet(false, true)) return
        poseRecorder?.abort()
    }

    /** Closes [processor] and [backend]. Must only run as a task on [analysisExecutor] (or,
     *  when that executor was never created, on the calling thread directly) — see [release]. */
    private fun closeBackendNow() {
        processor?.close()
        (backend as? AutoCloseable)?.close()
        processor = null
        backend = null
    }

    /** Releases all resources. Safe to call after [stop] or without a prior [stop].
     *
     *  [stop] first unbinds the camera so no new frames are dispatched, then [closeBackendNow]
     *  runs as a task ON [analysisExecutor] — the SAME single-thread executor that runs
     *  `analyze()` for every frame (see [bindCameraUseCases]) — so it can never run concurrently
     *  with an in-flight `analyze()` call. Without this, a frame could still be inside
     *  `backend.estimatePose()` (native MediaPipe `detect()`) while close() destroys it: a fatal
     *  SIGSEGV, not a catchable exception (same hazard/fix as
     *  `PoseBenchmarkActivity.switchBackend()`). `shutdown()` (not `shutdownNow()`) lets this
     *  queued task run to completion before the executor terminates, without blocking the
     *  calling thread on it. */
    fun release() {
        released = true
        stop()
        val executor = analysisExecutor
        if (executor != null) {
            executor.execute { closeBackendNow() }
            executor.shutdown()
        } else {
            closeBackendNow()
        }
        analysisExecutor = null
        voiceController?.shutdown()
        voiceController = null
        session = null
        sessionCreated = false
        resetLegsHint()
        placementListener = null
        tracker = null
        previewView?.let { container.removeView(it) }
        overlayView?.let { container.removeView(it) }
        previewView = null
        overlayView = null
    }
}
