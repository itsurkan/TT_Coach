# Smoke-test fixes + camera placement gate — Implementation Plan

> **For agentic workers:** execute via `superpowers:subagent-driven-development` (fresh sonnet subagent per task, review between tasks). Steps use `- [ ]` checkboxes. Never `git add -A`; add explicit paths; commit per task. Work directly on `main` in `/Users/itsurkan/Dev/personal/TT_Coach`. Do NOT touch `shared/src/jvmTest/kotlin/com/ttcoachai/shared/debug/` (uncommitted probes; read them for the replay approach only).

**Goal:** fix the defects found in the 2026-11-22 device smoke test (duplicate live reps, disabled placement gate, andrii-derived defaults, inconsistent Session Review numbers, stale Dashboard "This week", wrong model stamp) and add a camera placement monitor (start gate + mid-session guard).

**Architecture:** all logic in `shared/commonMain` (zero deps, TDD on JVM against fixtures); `app/` only wires UI/Android. Frozen code (ball tracking, MediaPipeMapper, etc.) untouched.

**Evidence (git-ignored):** `Videos/smoke_2026-11-22/run1_side_andrii_bands.json` (side-on, ~1766 frames @~23 fps, schema v2 COCO-17), `run2_side_then_45deg.json` (player turns ~45° toward camera at ts≈1484610300). Probes: `shared/src/jvmTest/.../shared/debug/{DuplicateRepProbe,YawGateProbe}.kt` (uncommitted; they load via `-Pttc.calib.json`).

**Order:** A -> B -> C -> E (all touch the LiveDrillSession / LiveTrainingController area, sequential). D, F, G independent (may run in parallel with the chain, but not with each other's shared files; D touches TTCoachApplication/TrainingActivity, which C also touches in `TrainingActivity` — so run D after C). H last.

**Known unrelated failure:** `MotionAnalyzerJsonTest` in the full `:app:testDebugUnitTest` is pre-existing/frozen legacy — always scope with `--tests`.

## Verified against the code (and deviations from the brief)

- Bug A confirmed: `LiveDrillSession.kt` — `emittedPeaks` (L83), dedup check L116, `computeRep` L117-127, `emittedPeaks.add` L131, `trim(minNeededIndex)` L153/L174. `RepEvent` fields: `atMs, cueCount, placementOk, startKeypoints, endKeypoints, metrics, cues`.
- Bug B confirmed at `LiveTrainingController.kt:367` (`cameraYawDeg = 0f,` inside `ensureSession`), `LiveDrillActivity.kt:301` and `:370`. `LiveCalibrationActivity.kt:296` already passes `null`. `DrillRepProcessor.computeRep` (L25-49) uses `cameraYawOverride ?: CameraAngleEstimator.estimateYawForStroke(...)`.
- `CameraAngleEstimator.frameYawDeg` is **private** (L111, `kp, aspectRatio, minScore`) and `percentile` is private (L129). Task C must widen/extract these (internal) rather than duplicate the formula.
- **CONTRADICTION (Bug D):** `docs/DESIGN_LIMITATIONS.md` L-43 header says `RESOLVED (production references removed, object kept)`, and L-49 text implies the same; the code still has production consumers: `TTCoachApplication.kt:86` (`defaultBands()`), `TrainingActivity.kt:171,277` (`defaultBands()`), `:185,:282` (`FOREHAND_ANDRII`). `BandBaselineSynthesizer`/`sigmaFromBand` do not exist anywhere (grep empty). `DrillFeedbackEngine` "standard" fallback claim in L-43 was not re-verified here — the executor of D1 must check it.
- Seed flag lives in `SettingsManager.kt:36-37` (`isDrillsSeeded`/`setDrillsSeeded`, key `seeded_drills_v1`); `SeededDrillsPolicy` is in `app/.../util/SeededDrillsPolicy.kt` (not `repository/`).
- `DashboardDataLoader` is in `app/.../helpers/DashboardDataLoader.kt` (not `utils/`). `UserSettings.weeklySessionsGoal` exists (default 7) and `SettingsManager.getWeeklySessionsGoal()` exists.
- `Videos/video_3` has `video_3_poses_mediapipe_lite.json` already, but its interval is unknown (must be re-exported with `--interval 17`); `Videos/video_4` has **no** MediaPipe export. `export_poses_mediapipe.py` exists with `--model lite|full|heavy --interval --out-dir`.
- `RepPoseCapture` (TrainingStateManager.kt:28-32) already has `flaggedTypes: Set<CorrectionType>`; `flagLatestRepPose` L166. `RepCarouselView.setReps` L106-120 reads `flaggedTypes`.
- `PoseSessionRecorder.MODEL_NAME` (L42) is a `private const` used at L140; the recorder is constructed in `LiveTrainingController.kt:207` with only `cacheDir`.
- `DrillTtsController` has `speak(SpokenFeedback)` / `showOnly`; no free-text speak — Task C adds a small `speakText(String)` or builds a `SpokenFeedback`; the executor must check `SpokenFeedback`'s constructor and `PresetVoiceController`'s TTS fallback path first.

---

## Task A — Interval-based dedup in LiveDrillSession (Bug A)

**Goal:** a stroke is emitted at most once and never overlaps an already-emitted stroke, even when buffer `trim()` clips its start and the detector re-finds a shifted peak.

**Files:**
- Modify: `shared/src/commonMain/kotlin/com/ttcoachai/shared/drill/LiveDrillSession.kt`
- Create (fixtures): `shared/src/commonTest/resources/fixtures/smoke_run1_side_mp.json`, `smoke_run2_side45_mp.json` (copies of the two evidence files; each < 1 MB; `git add -f` if ignored by the `Videos/` rules — they live under `shared/`, so normally not ignored)
- Create: `shared/src/jvmTest/kotlin/com/ttcoachai/shared/drill/LiveDrillSessionDedupTest.kt`; add loader entries to `shared/src/jvmTest/kotlin/com/ttcoachai/shared/TestFixturesV2.kt` (follow the existing `*_rtm.json` loader pattern) — files are schema v2 so `PoseJsonV2Parser` loads them.

- [ ] **Step 1: copy fixtures + loader.** `cp Videos/smoke_2026-11-22/run1_side_andrii_bands.json shared/src/commonTest/resources/fixtures/smoke_run1_side_mp.json` (same for run2). Add `TestFixturesV2.smokeRun1SideMp()` / `smokeRun2Side45Mp()`.
- [ ] **Step 2: failing test first.** Replay helper (mirror `LiveDrillSessionParityTest` + `DuplicateRepProbe`): build `LiveDrillSession` with the same ctor args the parity test uses (baseline = `ShippedBaselines.FOREHAND_ANDRII`, empty rules ok), feed frames one by one with their `timestampMs`, collect `RepEvent`s via `onRep`. Tests, per fixture:
  1. `atMs` strictly increasing; no duplicate `atMs` (run2 currently: 76 emitted / 55 unique).
  2. Emitted stroke intervals do not overlap — `RepEvent` has no start ts, so add `startMs: Long` to `RepEvent` (default-less, update all constructors/tests) and assert `startMs[i] > atMs[i-1]`.
  3. `|emitted - batchRepCount| <= 2` where batchRepCount = `ForehandDriveDrillAnalyzer`/`MovementAnalyzer` rep count on the same frames (see `LiveDrillSessionParityTest` for how it obtains the batch count).
  Run: expect FAIL on run2 (duplicates).
- [ ] **Step 3: implement.** In `LiveDrillSession`: add `private var lastEmittedEndMs = Long.MIN_VALUE` (reset in `reset()`); in the stroke loop compute `startTs = frames[stroke.startFrame].timestampMs`, `endTs = frames[stroke.endFrame].timestampMs`; skip (do not emit, do not call computeRep) when `startTs <= lastEmittedEndMs`, or when `stroke.startFrame == 0 && frames.size` has been trimmed at least once (track `bufferTrimmed: Boolean` set in `trim()` when dropCount>0 — i.e. start frame is the clipped buffer edge). On emit: `lastEmittedEndMs = endTs`; keep `emittedPeaks` as secondary guard or delete it (prefer delete to avoid two dedup systems). Add `startMs = startTs` to the `RepEvent`. Caveat to note in KDoc: a stroke genuinely clipped by trim is dropped, never half-reported; `minNeededIndex` logic already prevents trimming un-stabilized strokes, so only already-emitted re-detections should hit the clip rule.
- [ ] **Step 4: verify.** `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.LiveDrillSessionDedupTest" --tests "com.ttcoachai.shared.drill.LiveDrillSessionParityTest" --tests "com.ttcoachai.shared.drill.LiveDrillSessionStabilityTest"` all green; then `./gradlew :app:testDebugUnitTest --tests "com.ttcoachai.pose.LiveTrainingControllerTest"` (RepEvent ctor change).
- [ ] **Step 5: commit** explicit paths. `fix(shared): LiveDrillSession interval-based rep dedup (no duplicate/overlapping live reps)`

---

## Task B — Re-enable the live placement gate (Bug B)

**Goal:** live drills use `CameraAngleEstimator` per rep like calibration; `placementOk` becomes meaningful.

**Files:** Modify `app/.../pose/LiveTrainingController.kt` (L367 `cameraYawDeg = 0f,` -> remove/`null`), `app/.../pose/LiveDrillActivity.kt` (L301, L370). Test: extend `shared/.../drill/LiveDrillSessionDedupTest.kt` (or new `LivePlacementGateTest.kt`).

- [ ] **Step 1: failing test.** Replay run2 through `LiveDrillSession(cameraYawDeg = null, maxCameraYawDeg = DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG)`: assert reps before ts≈1484610300 have `placementOk == true` (yaw 1.4–10.7° measured) and reps after the turn (30.8–43.9° measured) have `placementOk == false` and `cueCount == 0`. Run1: all `placementOk` (allow the last rep if the player turns away — assert >=90%). FAIL expected only if session default differs; at minimum this pins the behavior with `null`. Also add a guard test that the production default of `LiveDrillSession.cameraYawDeg` is null.
- [ ] **Step 2: implement.** Delete the `cameraYawDeg = 0f` argument at the three sites (keep `LiveDrillSession`'s param default null). Add a one-line comment: "Live path must NOT pin yaw — pinning disabled the placement gate (smoke 2026-11-22)". Leave `ShippedBaselines` yaw pin and `DrillCalibrator.DEFAULT_MAX_CAMERA_YAW_DEG` (30°) alone.
- [ ] **Step 3: verify.** `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.LiveDrillSession*"`; `./gradlew :app:assembleDebug`.
- [ ] **Step 4: commit.** `fix(app): live drill no longer pins cameraYawDeg=0 — placement gate active`

---

## Task C — CameraPlacementMonitor + start gate + mid-session guard (Feature C)

Split into C1 (pure logic), C2 (controller wiring + cue suppression), C3 (UI overlay/strings/TTS).

### C1 — Pure monitor (shared)

**Files:**
- Modify: `shared/.../analysis/CameraAngleEstimator.kt` — make `frameYawDeg` and `percentile` `internal` (or add an `internal fun frameYawDeg(kp, aspectRatio)` wrapper using the same `minScore` default); no behavior change (existing `CameraAngleEstimator` tests stay green).
- Create: `shared/src/commonMain/kotlin/com/ttcoachai/shared/drill/CameraPlacementMonitor.kt`
- Test: `shared/src/jvmTest/kotlin/com/ttcoachai/shared/drill/CameraPlacementMonitorTest.kt` (fixtures from Task A) + a pure synthetic test in `commonTest/.../CameraPlacementMonitorSyntheticTest.kt`.

API outline:
```kotlin
enum class PlacementState { UNKNOWN, SIDE_ON, NOT_SIDE_ON }
class CameraPlacementMonitor(aspectRatio: Float, windowMs: Long = 2500,
    minFrames: Int = 20, enterNotSideOnDeg: Float = 20f, returnSideOnDeg: Float = 15f) {
    fun onFrame(keypoints: List<Keypoint2D>, timestampMs: Long): PlacementState
    val state: PlacementState; val lastP20Deg: Float?
    fun reset()
}
```
Logic: ring of (ts, yaw?) for the last `windowMs`; drop frames whose yaw is null (low score); if valid count < `minFrames` -> UNKNOWN (and state UNKNOWN); else p20 (same nearest-rank `percentile(…, 0.2f)`); hysteresis: from UNKNOWN/SIDE_ON go NOT_SIDE_ON when p20 > 20; from NOT_SIDE_ON return SIDE_ON when p20 < 15; from UNKNOWN with p20 in [15,20] -> SIDE_ON (first verdict is side-on unless >20). Aspect ratio: monitor takes it as ctor param (callers pass the analyzed-frame aspect, same value as the session).

- [ ] **Step 1: failing tests.** Synthetic: frames with a profile skeleton (shoulders nearly overlapping in x) -> SIDE_ON after ≥20 frames; frontal skeleton -> NOT_SIDE_ON; <20 valid frames -> UNKNOWN; hysteresis: p20 oscillating between 15 and 20 does not flip. Fixture: run1 -> state SIDE_ON for >=95% of post-warm-up frames (allow the last ~1 s turn-away); run2 -> SIDE_ON before ts≈1484610300 and NOT_SIDE_ON within ~3 s after, and stays there (window p20 measured: side 1.9–10.3°, 45° 32–44°). Print the window-p20 range in the test output for the record.
- [ ] **Step 2: implement.** As outlined. No allocation-heavy per-frame sorting beyond window size (~60 floats; fine).
- [ ] **Step 3: verify.** `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.CameraPlacementMonitor*" --tests "com.ttcoachai.shared.analysis.CameraAngleEstimator*"`.
- [ ] **Step 4: commit.** `feat(shared): CameraPlacementMonitor (rolling p20 yaw, hysteresis) + tests on smoke fixtures`

### C2 — Controller wiring (start gate state machine + cue suppression)

**Files:** Modify `app/.../pose/LiveTrainingController.kt`, `app/.../TrainingActivity.kt` (timer start + `decideCameraModeAndStart` call sites), `shared/.../drill/LiveDrillSession.kt` (add `placementProvider: () -> Boolean = { true }` — "side-on right now"; when false: rep marked `placementOk=false`, cues emptied, cadence not offered). Test: `LiveDrillSession` test for the provider in `LiveDrillSessionDedupTest`/new `LiveDrillSessionPlacementGuardTest.kt`; app-side pure state machine as a small testable class `PlacementGate` in `shared/.../drill/PlacementGate.kt`.

`PlacementGate` (pure, shared): input `(state: PlacementState, nowMs, bypassed: Boolean)`, output `GateState { WAITING, STARTED }`; STARTED once SIDE_ON has held continuously >= 1500 ms (any non-SIDE_ON resets the clock) or `bypass()` called. Once STARTED it never returns to WAITING (mid-session handled by guard).

- [ ] **Step 1: failing tests.** PlacementGate: 1499 ms SIDE_ON -> WAITING, 1500 -> STARTED; a NOT_SIDE_ON blip resets; bypass -> STARTED. Session guard: with `placementProvider` false during a rep's `endFrame` time (provider is queried per rep at emit), event has `placementOk=false`, `cueCount=0`, and `onFrame` returns no feedback.
- [ ] **Step 2: implement.** Controller owns one `CameraPlacementMonitor` fed from the same frame callback that feeds `session.onFrame`; frames are fed to the monitor always (preview stage), but to `session`/pose recorder/stat timer only after gate STARTED. `placementProvider = { monitor.state != NOT_SIDE_ON }` (UNKNOWN counts as allowed so brief detection dropouts don't mute cues). Expose `placementState`/`gateState` via a listener interface (`onPlacementChanged(state)`, `onGateStarted()`) for the activity. `TrainingActivity` must not start its session timer/`TrainingStateManager.startSession` until `onGateStarted` (review all 4 `decideCameraModeAndStart` call sites; ensure discard/<5 s guards still abort the pose recording — `PoseSessionRecorder` starts only at gate START so pre-gate frames are never recorded).
- [ ] **Step 3: verify.** `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.PlacementGate*" --tests "com.ttcoachai.shared.drill.LiveDrillSession*"`; `./gradlew :app:testDebugUnitTest --tests "com.ttcoachai.pose.LiveTrainingControllerTest"`; `./gradlew :app:assembleDebug`.
- [ ] **Step 4: commit.** `feat(app): placement start gate + mid-session cue suppression wiring`

### C3 — UI overlay, strings, spoken prompt

**Files:** Modify `app/src/main/res/layout/activity_training.xml` (add two overlay panels as children over the `PreviewView`, NOT a separate screen: `placementPromptPanel` (title, hint, "Start anyway" text button) and a compact `placementBanner`), `app/.../managers/TrainingUIController.kt` (show/hide methods), `app/.../TrainingActivity.kt` (listener glue), `app/src/main/res/values/strings.xml` + `values-uk/strings.xml`, `app/.../pose/DrillTtsController.kt` (+ `PresetVoiceController` if it owns the voice path for the spoken line), styles in `styles.xml` only if no existing `TTC.*` fits (prefer `TTC.Card`, `TextAppearance.TTC.Title.Card`, `TextAppearance.TTC.Body.Secondary`, `TTC.Button.Ghost`).

Strings (EN / UA): `placement_prompt_title` "Stand side-on to the camera" / "Станьте боком до камери"; `placement_prompt_hint` "Put the phone at hip height, perpendicular to your stroke line." / UA equivalent; `placement_start_anyway` "Start anyway" / "Почати все одно"; `placement_banner_turn` "Turn side-on to the camera" / "Стань боком до камери"; `placement_spoken_turn` same text for speech.

- [ ] **Step 1: failing test.** Pure throttle logic as a tiny shared class `ThrottledPrompt(minIntervalMs = 8000)` with `shouldFire(nowMs): Boolean` in `shared/.../drill/` — test: fires at t=0, not at 7999, fires at 8000, `reset()`. (The only JVM-testable part.)
- [ ] **Step 2: implement.** Prompt panel visible while gate WAITING (camera preview + skeleton overlay stay live behind it); "Start anyway" calls `gate.bypass()`. Banner visible while `placementState == NOT_SIDE_ON` after START; on transition into NOT_SIDE_ON and every >=8 s while it persists (via `ThrottledPrompt`) speak `placement_spoken_turn` through the existing TTS fallback in the current coach language; banner hides on SIDE_ON. Voice must not collide with an in-flight cue: if `voiceController.isBusy()`, skip that attempt (throttle not consumed).
- [ ] **Step 3: verify.** `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.ThrottledPrompt*"`; `./gradlew :app:assembleDebug`; run UA/EN lint check `./gradlew :app:lintDebug` only if already part of the project routine (otherwise skip). Visual check is the orchestrator's on-device step.
- [ ] **Step 4: commit.** `feat(app): placement prompt overlay, banner and spoken turn-side-on cue (EN+UA)`

---

## Task E — Consistent Session Review numbers (Bug E)

**Definitions (decided):** per rep, state is EXCLUDED (`placementOk=false` or monitor NOT_SIDE_ON at emit) / CLEAN (no GENERATED cue on a precise-degree metric per `MetricPrecisionPolicy`; qualitative `stroke_speed`/`coil_ratio` never make a rep an error) / FLAGGED. Accuracy = CLEAN / (CLEAN + FLAGGED) x 100; excluded not in the denominator. Chart buckets average the same per-rep 100/0. Clean/Error tile, carousel label and recent-reps strip read the GENERATED set (pre-cadence, post chip-filter). "Flagged N time(s)" -> "Coached N time(s)" (emitted cues).

**Files:**
- Create: `shared/src/commonMain/kotlin/com/ttcoachai/shared/drill/RepVerdict.kt` — `enum RepState {EXCLUDED, CLEAN, FLAGGED}`, `fun classify(placementOk: Boolean, generatedCues: List<FeedbackCue>): RepState` using `MetricPrecisionPolicy.precisionFor(cue.metricKey)`.
- Modify: `LiveDrillSession.kt` (RepEvent already carries `cues` = all generated cues; add `generatedCues` filtered by `cueFilter` = after chip filter, pre-cadence — i.e. `rep.cues.filter(cueFilter)`; keep emitted separate as today), `LiveTrainingController.kt` (`synthesizeAnalysisResult` L121-129 -> score `100f` CLEAN, `0f` FLAGGED, EXCLUDED must not enter the score average — see below; the `flagLatestRepPose` call L340 stays for emitted cues, add a new call recording generated types on the rep capture), `TrainingStateManager.kt` (`RepPoseCapture` gains `generatedTypes: Set<CorrectionType>`; new `recordGeneratedTypes`; "Flagged" counter source L140-143 stays emitted but is reworded), `RepCarouselView.kt` (L111-115 read `generatedTypes`), `FeedbackExplanationSheet.kt` (L118-131 same), `CloudSyncManager.kt` (~L312 accuracy: mean over non-excluded reps' 100/0), `SessionAnalyticsBuilder.kt` (clean = score>=80 stays valid with 100/0; exclude placement-failed reps — check how it currently treats score 0 for placement failure and make EXCLUDED reps skipped, not 0), strings (`flagged` -> `coached`) EN+UA.
- Seam for EXCLUDED: `AnalysisResult` has no "excluded" flag. Executor must pick the least invasive: do NOT add an `AnalysisResult` field if it is a legacy model used by frozen code; instead keep excluded reps out of `TrainingStateManager`'s scored list but still counted in a separate `excludedReps` counter that is persisted only if a trivial field exists (else shown as "N reps ignored — camera not side-on" in the live summary only). Report the chosen seam in the commit message.

- [ ] **Step 1: failing tests.** shared: `RepVerdictTest` (no cues -> CLEAN; only `stroke_speed` cue -> CLEAN; `elbow_angle` cue -> FLAGGED; `placementOk=false` -> EXCLUDED regardless). app: extend `LiveTrainingControllerTest` — `synthesizeAnalysisResult` returns 100/0 and EXCLUDED path not scored; a pure-function accuracy test (`SessionStatsCalculator`/wherever accuracy is computed: 3 clean, 1 flagged, 2 excluded = 75%).
- [ ] **Step 2: implement** as listed. Grep every reader of `overallScore` thresholds (>=80 good, >=70 successful) to confirm 100/0 stays compatible (`SessionStatsCalculator`).
- [ ] **Step 3: verify.** `./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.RepVerdictTest"`; `./gradlew :app:testDebugUnitTest --tests "com.ttcoachai.pose.LiveTrainingControllerTest" --tests "com.ttcoachai.managers.*" --tests "*SessionAnalytics*"`; `./gradlew :app:assembleDebug`.
- [ ] **Step 4: commit** (may be split in two: shared classifier; app wiring). `fix(app): single rep-verdict definition for Session Review accuracy, clean/error, carousel, strip`

---

## Task D — Protocol-compliant shipped bands + band-based σ-carrier (Bug D)

### D1 — BandBaselineSynthesizer (what L-43 claimed)

**Files:** Create `shared/src/commonMain/kotlin/com/ttcoachai/shared/drill/BandBaselineSynthesizer.kt`; test `shared/src/commonTest/kotlin/com/ttcoachai/shared/drill/BandBaselineSynthesizerTest.kt`; modify `app/.../TrainingActivity.kt` (L185 and L282: standard path baseline = `BandBaselineSynthesizer.fromBands(bands)` instead of `ShippedBaselines.FOREHAND_ANDRII`; first check how `DrillFeedbackEngine` uses the baseline in "standard" mode so σ only is consumed); also check `DrillFeedbackEngine` for the "derives σ directly from the violated band" statement in L-43 and record the truth in the commit message.

Signature: `fun fromBands(bands: Map<String, MetricBand>): PersonalBaseline` — per metric: `mean = (lo+hi)/2`, `sigma = (hi-lo)/4` (so `mean ± 2σ` round-trips to the band), `repCount` = a fixed sentinel large enough to pass any min-rep checks (document), `cameraYawDeg = 0f` + doc that it is a σ-carrier only. Use the real band/baseline type names from `ShippedBaselines.defaultBands()` and `PersonalBaseline`.

- [ ] **Step 1 failing test:** round-trip `defaultBands`-shaped input -> synthesized `metricStats` mean/σ; `mean ± 2σ` reproduces lo/hi; zero-width band -> σ floor (min epsilon, avoid divide-by-zero in severity). **Step 2 implement. Step 3 verify:** `./gradlew :shared:jvmTest --tests "*BandBaselineSynthesizerTest"`, `./gradlew :app:assembleDebug`. **Step 4 commit:** `feat(shared): BandBaselineSynthesizer; standard path uses band-derived sigma carrier instead of FOREHAND_ANDRII`

### D2 — Derive new default bands from video_3 + video_4  **STOP-AND-REPORT CHECKPOINT**

**Files:** Create `shared/src/jvmTest/kotlin/com/ttcoachai/shared/drill/ProtocolBandsDerivationHarness.kt` (pattern: `ShippedBaselineDerivationHarness` + `CalibrationDiagnosticsHarness`; takes two JSONs via `-Pttc.bands.json=a.json,b.json`, runs each through the live calibration path, pools KEPT reps (post 2σ exclusion per clip) across both clips, prints per-metric n/mean/σ/mean±2σ, and the per-clip numbers for comparison). Data: `Videos/video_3/video_3_poses_mediapipe_lite_i17.json`, `Videos/video_4/video_4_poses_mediapipe_lite_i17.json` (git-ignored).

- [ ] **Step 1: export.** `.venv/bin/python scripts/poses/export_poses_mediapipe.py Videos/video_3/video_3.mp4 --model lite --interval 17 --out-dir /tmp-or-scratchpad/...` then same for video_4. (Check the script's exact `--out-dir` semantics and that the default output name `<video>_poses_mediapipe_lite.json` does not overwrite the existing video_3 file unintentionally — write to the scratchpad dir or a new name; the existing file's interval is unknown.) In a worktree the `.venv` is missing; on `main` it exists.
- [ ] **Step 2: harness** (no assertions on the numbers; it prints). Run `./gradlew :shared:jvmTest --tests "*ProtocolBandsDerivationHarness" -Pttc.bands.json=... -i`.
- [ ] **Step 3: STOP. Report the derived table to the orchestrator** (per-clip and pooled, n kept reps per clip, sanity anchor: `knee_bend` should be near the 130–160° the user validated on device). Do NOT write `ShippedBaselines` constants, seeds, or docs wiring until the orchestrator confirms. Commit only the harness: `test(shared): ProtocolBandsDerivationHarness (pooled video_3+video_4)`.

### D3 — Wire the new bands + reseed (after the orchestrator OK)

**Files:** Modify `shared/.../drill/ShippedBaselines.kt` (new `FOREHAND_PROTOCOL_BANDS` constant + `protocolDefaultBands()`; `defaultBands()` and `FOREHAND_ANDRII` stay for tests/harness, with a KDoc "no production references"), `app/.../TTCoachApplication.kt` (L86: use protocol bands; flag `seeded_drills_v2`), `app/.../managers/SettingsManager.kt` (L36-37: new key/accessors `isDrillsSeededV2`), `app/.../util/SeededDrillsPolicy.kt` (`reseedBands(existing, oldDefaultJson, newJson)`: for each seeded id, overwrite `perPhaseTargetsJson` only when it still equals the OLD andrii-derived default JSON — compare the string produced by encoding `ShippedBaselines.defaultBands()` through `PerPhaseTargetsCodec`), `app/.../TrainingActivity.kt` (L171, L277 fallbacks -> protocol bands), `docs/shipped-baseline-derivation.md` + `docs/shipped-baseline-derivation.uk.md` (new section: clips, commands, interval, pooled kept-rep counts, numbers, date). Tests: `SeededDrillsPolicyTest` (app/src/test): equal-to-old JSON -> overwritten; user-edited JSON -> untouched; missing row -> seeded; flag v2 unset on an install that has v1 set -> reseed runs once. `ShippedBaselinesTest` for the new constant (bands bracket their means; knee_bend within sane range).

- [ ] **Steps:** failing tests -> implement -> `./gradlew :shared:jvmTest --tests "*ShippedBaselinesTest"`, `./gradlew :app:testDebugUnitTest --tests "*SeededDrillsPolicy*"`, `./gradlew :app:assembleDebug` -> verify `grep -rn "FOREHAND_ANDRII" app/src/main` is empty and `grep -rn "defaultBands()" app/src/main` is empty -> commit `feat: protocol-derived shipped default bands (video_3+video_4) with safe reseed (seeded_drills_v2)`.

---

## Task F — Dashboard "This week" (Bug F)

**Files:** Modify `app/.../helpers/DashboardDataLoader.kt` (L37-38 area: `weeklyDone` = count of sessions with `startTime` in `[weekStart, weekEnd)` from the SAME `sessions` list/week window `buildWeek` uses; `weeklyGoal` from `SettingsManager.getWeeklySessionsGoal()` / `UserSettings.weeklySessionsGoal` — pass in via the loader's existing deps; coerce goal >=1), `app/.../fragment/DashboardFragment.kt` (call `loadDashboardData()` also in `onResume`, guard against double-load on first start). Extract the week-window math into a pure internal fun (e.g. `WeekWindow.of(nowMs, zone)` + `countInWeek(sessions)`) if `buildWeek` is not already pure. Test: `app/src/test/java/com/ttcoachai/helpers/DashboardWeekTest.kt`.

- [ ] **Step 1: failing test.** Sessions at: Mon 00:00 (in), Sun 23:59 (in), previous Sun (out), next Mon (out); weekStart convention must match `buildWeek` (read it; do not assume Monday). Assert `weeklyDone`, `weekBars` heights, goal from settings (not 7).
- [ ] **Step 2: investigate empty bars** for this week's sessions: check `buildWeek` filter fields (`startTime` vs `endTime`, `strokeCount > 0`, timezone handling, bar height derived from `strokeCount`/`duration`); live RTM sessions may save `strokeCount=0` or a different `startTime` unit — fix the cause if it is in the loader; if it is in session-save code outside the loader, report instead of expanding scope.
- [ ] **Step 3: implement + verify.** `./gradlew :app:testDebugUnitTest --tests "*DashboardWeek*"`; `./gradlew :app:assembleDebug`.
- [ ] **Step 4: commit.** `fix(app): dashboard weekly count from week window + user goal; refresh on resume`

---

## Task G — Stamp the real pose backend in uploaded JSON

**Files:** Modify `app/.../pose/PoseSessionRecorder.kt` (L42 `MODEL_NAME` const -> ctor param `modelName: String`, used at L140), `app/.../pose/LiveTrainingController.kt` (L207: pass a name from `PoseBackendVariant`), `app/.../pose/PoseBackendFactory.kt` (add `fun PoseBackendVariant.modelLabel(): String`: e.g. `"mediapipe-pose-lite-gpu"`, lower-case, `_`->`-`), test `app/src/test/.../PoseSessionRecorderTest.kt` (extend: header contains the passed model) + a tiny `PoseBackendVariantLabelTest`. Update the existing recorder tests' constructor calls.

- [ ] **Steps:** failing test (header `model` == `"mediapipe-pose-lite-gpu"`; all 4 variants map uniquely) -> implement -> `./gradlew :app:testDebugUnitTest --tests "com.ttcoachai.pose.PoseSessionRecorderTest" --tests "*PoseBackendVariantLabel*"` -> remove the "MODEL_NAME still stamps rtmpose-m" note in CLAUDE.md (Task H) -> commit `fix(app): stamp real pose backend variant in uploaded session JSON`.

---

## Task H — Docs (lean: one writer, no SDD review loop)

**Files:** `docs/DESIGN_LIMITATIONS.md`, `CLAUDE.md` (project root; checked-in per the session snapshot — grep the real file before editing, the snapshot can lag).

- [ ] **L-43:** correct the status record: "RESOLVED" header previously claimed production references were removed but production code still used `FOREHAND_ANDRII`/`defaultBands()` and `BandBaselineSynthesizer` did not exist; genuinely resolved on 2026-11-22 (D1+D3), cite commits.
- [ ] **L-49:** production no longer consumes andrii-derived numbers; new bands from video_3+video_4 (record derivation doc link).
- [ ] **L-25:** note the live gate was disabled by hard-coded `cameraYawDeg = 0f` in `LiveTrainingController`/`LiveDrillActivity` until 2026-11-22.
- [ ] **New entries (next free L-numbers; check the file's last number):** (1) duplicate-rep emission — RESOLVED, interval/watermark dedup, `LiveDrillSession` clips; (2) placement monitor thresholds (2500 ms window, p20, enter >20°, return <15°, ≥20 frames, 1500 ms start hold) measured on ONE subject / ONE turn — PROVISIONAL; (3) review-stat definitions (EXCLUDED/CLEAN/FLAGGED, accuracy formula, "Coached N times").
- [ ] **CLAUDE.md:** add a short "Camera placement monitor (2026-11-22)" blurb under Current direction; gotchas: live path must not pin `cameraYawDeg`; `LiveDrillSession` dedup is interval-based (`lastEmittedEndMs`), not exact-peak-ts; uploaded session JSON now carries the real backend label (remove the known-limitation sentence about `rtmpose-m`).
- [ ] **Verify:** `git diff --stat` shows only these two files. **Commit:** `docs: smoke-fix wrap-up (L-43/L-49/L-25 corrections, placement monitor, review definitions)`.

---

## Final (orchestrator, not in this plan)
Build + install on the phone and re-run the 3-scenario smoke: side-on run (no duplicates, review numbers agree), 45° run (prompt/banner, cues muted, spoken prompt every >=8 s), uncalibrated seeded drill with the new bands; dashboard shows this week's sessions.
