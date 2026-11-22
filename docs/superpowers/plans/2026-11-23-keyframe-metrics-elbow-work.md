# Key-frame metrics + elbow work/wind-up — Implementation Plan

**Goal:** Sample each coaching metric at its own slow key frame (wind-up or finish) through ONE shared function used by live, calibration and batch paths; replace `elbow_angle` coaching with `elbow_windup` + `elbow_work` (lower-bound-only cues); re-derive protocol bands at the new frames.

**Evidence:** `tmp/keyframe_metric_stability.md` (probe: `shared/src/jvmTest/kotlin/com/ttcoachai/shared/debug/KeyFrameStabilityProbe.kt` — uncommitted, never edit or commit that directory).

**Execution:** subagent-driven (sonnet), on `main` in the main checkout, one task at a time. Task 3 STOPS for user approval.

## Global Constraints (binding decisions, verbatim)

D1. Each metric is sampled at its own key frame through ONE shared function used by all three paths: live `DrillRepProcessor.computeRep`, calibration `MovementCalibrator.calibrate`, batch `MovementAnalyzer.analyze` (same pattern as `DerivedMetrics.merge`; same `view.xScale`). Key frames: WINDUP = existing `StrokeKeyFrames.windupFrame`. FINISH = new `StrokeKeyFrames.finishFrame` = frame with minimum wrist y (highest wrist) in [contact .. stroke.endFrame], where contact = argmax of 3-frame-smoothed raw wrist speed (real timestamps) in [peak, min(endFrame, peak+250 ms)] — match the probe's definitions. Sampling value = median of the metric over key frame ±1 frame, ignoring nulls (null if all null).

D2. Coaching keys (DrillMetrics.ALL_KEYS becomes 8):
 - knee_bend @ WINDUP
 - torso_lean @ WINDUP
 - shoulder_angle @ FINISH
 - follow_through_angle_2d = elbow angle @ FINISH
 - NEW `elbow_windup` = elbow angle (shoulder-elbow-wrist) @ WINDUP — lower bound only ("arm open in the backswing")
 - NEW `elbow_work` = elbow(WINDUP) − elbow(FINISH), signed (negative = the elbow opened during the stroke); null if either side null — lower bound only
 - stroke_speed and coil_ratio unchanged.
 - `elbow_angle` leaves the coaching key set (keep the constant/function for the viewer and legacy, like shoulder_tilt).

D3. CorrectionType: ELBOW_BEND is re-pointed to `elbow_work`, labels "Elbow work" / "Робота ліктя". NEW CorrectionType ELBOW_WINDUP → `elbow_windup`, labels "Elbow at wind-up" / "Лікоть на замаху". RTM visible set = 8 (`CorrectionTypeAvailability`). Cover all 6 places from the CLAUDE.md gotcha incl. `FeedbackExplanationCatalog.TABLE` EN+UA, plus a new chip in the training bottom sheet (`TrainingUIController.correctionChipPairs` + layout) and `FeedbackFragment`. LEGACY path chip set unchanged.

D4. One-sided cueing: `elbow_work` and `elbow_windup` cue ONLY below their lower bound, in standard band mode AND personal-baseline mode (BaselineRuleFactory's 2σ rule must not fire on the high side for them). One explicit single-source policy (e.g. a lower-only key set) read by every place that turns a deviation into a cue.

D5. Precision: both new keys are precise degrees → add to the `MetricPrecisionPolicy` allowlist. Cue text: elbow_windup low → EN "Open your elbow more in the backswing" / UA "Розкривай лікоть на замаху"; elbow_work low → EN "Use your forearm more" / UA "Активніше працюй передпліччям". Add phrases to `poses_viewer/src/drill2d/voiceStyle.ts` and port verbatim to `VoicePresetCatalog`; verify a missing recorded clip falls back to TTS (report how).

D6. SanityBounds: elbow_windup uses elbow_angle's bounds; elbow_work must accept negatives (it is valid if both elbow samples passed sanity).

D7. Bands: protocol bands are re-derived at the new frames from video_3 + video_4 via the real code (a harness/test that prints the numbers) in a task that STOPS and reports numbers for user approval — bands are NOT committed in that task. The old user overrides (knee 120-155, shoulder 18.6-46.6) were set at the old peak and are invalid. Lower-bound-only keys need a band with only a minimum: check whether the band model/editor/codec/`BandBaselineSynthesizer.fromBands` support an open max; if not, specify the minimal change. A later task commits approved bands as FOREHAND_PROTOCOL_BANDS (keep the old sets for migrations) + `seeded_drills_v5` migration on the general seeded row (same pattern as v3/v4 in SeededDrillsPolicy/SettingsManager/TTCoachApplication: only overwrite values still equal to the previously shipped ones). Editor rows bound to ALL_KEYS → 8 rows, EN+UA labels. `PerPhaseTargetsCodec`: old `elbow_angle` values must NOT map to any new key (meaning changed).

D8. Snapshots: `StrokeSnapshotSelector.snapshotFrameFor` / `SnapshotGeometry.highlightFor` — ELBOW_WINDUP highlights the elbow on the wind-up frame; ELBOW_BEND (work) highlights the elbow on the finish frame; choose the minimal consistent change.

D9. Personal baselines missing the new keys simply don't cue them (existing behaviour); players re-calibrate. No Room migration.

D10. Docs task last: CLAUDE.md taxonomy table + gotchas, docs/DESIGN_LIMITATIONS.md (L-58 largely superseded: only stroke_speed/coil still depend on peak/drive timing; add a new L entry for anything left open), docs/shipped-baseline-derivation.md + .uk.md.

**Repo rules:** `git add` explicit paths only, never `-A`; commit per task with trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`; app tests scoped with `--tests` (`MotionAnalyzerJsonTest` is pre-existing red); Gradle output to `tmp/gradle.log` then grep (`./gradlew ... > tmp/gradle.log 2>&1; grep -E "FAILED|BUILD|error:" tmp/gradle.log`); JDK pin already in `~/.gradle`.

## Verified against the code

Seams confirmed (all under `shared/src/commonMain/kotlin/com/ttcoachai/shared/` unless noted):
- Exactly three metric-extraction sites, each `extractAtPeak(...) + DerivedMetrics.merge(...)`: `drill/DrillRepProcessor.kt:46-47` (live + `ForehandDriveDrillAnalyzer`), `drill/MovementCalibrator.kt:76-80`, `drill/MovementAnalyzer.kt:108-110`. Calibrator/analyzer pass `definition.metrics`; all three definitions (`movements/ForehandDrive.kt:21`, `ForehandDriveGeneral.kt:39`, `BackhandDrive.kt:18`) use `CoreMetricSpecs.ALL`, so replacing the call loses no per-definition behaviour (but `definition.metrics` stops driving extraction; it still drives `MovementDefinition.precisionFor`).
- `drill/DerivedMetrics.kt:26-52` samples follow-through at `stroke.endFrame` (±70 ms) — this is what FINISH replaces. `StrokeKeyFrames.windupFrame` exists (`drill/StrokeKeyFrames.kt:27-43`), takes `(stroke, frames, handedness, minScore)`, falls back to `startFrame`.
- ALL cues come from one sink: `drill/DrillFeedbackEngine.evaluateRep` (4-arg overload, loop over rules; direction from `delta > 0`). Both paths feed it: standard mode = `RangeRule`s from `BaselineRuleFactory.applyRangeOverrides` (`analysis/BaselineRuleFactory.kt:~60-75`), baseline mode = `ConsistencyRule` 2σ from `defaultRules` (`:~28-45`, evaluated in `analysis/FrameRuleEvaluator.kt:46-55`, symmetric). So the one-sided policy is a single filter in `evaluateRep` after `direction` is known.
- Band model is `Map<String, ClosedRange<Double>>` everywhere (`ShippedBaselines.kt:38-74`, `TrainingActivity.kt:170-187,229-233`). `RangeRule` with `max = +Infinity` evaluates fine (`FrameRuleEvaluator.evaluateRange`), but: (a) `BandBaselineSynthesizer.fromBands` computes `std=(hi-lo)/4` → Infinity, `mean` Infinity → severity 0; (b) `PerPhaseTargetsCodec.encode` uses `JSONArray.put(Double.POSITIVE_INFINITY)` which `org.json` rejects; (c) editor `encodeAdvancedTargets` (`ui/ExerciseEditorActivity.kt:340-351`) skips a row if either field is blank. So **open max is NOT supported**; minimal change specified in Task 4.
- Precision/deadband: `MetricPrecision.kt:16-22` allowlist; `CueDeadbands.forMetric` reads it (3° floor applies to the new keys automatically).
- Sanity: `SanityBounds` map is built from `CoreMetricSpecs.ALL` only (`drill/SanityBounds.kt:14-15`); unlisted keys pass (`isSane` default true), so `elbow_work` negatives are accepted by default; the sanity gate for `elbow_windup` must come from a spec.
- `DrillFocus.METRICS_BY_FOCUS` (`drill/DrillFocus.kt:30-45`) lists `elbow_angle` under ARM; `filterBands`/`filterRules` drop any key not mapped — **new keys must be added to ARM or a focus-restricted drill silently loses those cues** (not mentioned in the decisions).
- Voice: `VoicePresetCatalog` has 6 `Preset` blocks (3 styles x EN/UK, `drill/VoicePresetCatalog.kt:44-135`); `VoicePresetCatalogTest.everyRuntimeMetricKeyResolvesForEveryPresetLangDirection` (`commonTest/.../VoicePresetCatalogTest.kt:81-97`) requires BOTH directions for every `ALL_KEYS` key, so the unreachable `up` phrase must still exist. On-screen text: `CoreMessageTemplates` (`drill/CoreMessageTemplates.kt`), missing entries fall back (`MessageTemplates.format`), `MessageTemplatesTest:60-70` only needs non-blank. TTS fallback confirmed: `app/.../pose/PresetVoiceController.kt:107-127` — `phraseFor` -> `manifest.lookup(langCode, phrase)`; a null entry (phrase not in `app/src/main/assets/voice/<style>/manifest.json`) falls through to `speakTts(phrase ?: feedback.message)`. New phrases therefore speak via TTS until clips are recorded offline via the web tooling.
- CorrectionType: 6 places confirmed — `SnapshotGeometry.highlightFor` (`feedback/SnapshotGeometry.kt:93-`, ELBOW_BEND at :114), `StrokeSnapshotSelector.snapshotFrameFor` (`feedback/StrokeSnapshotSelector.kt:164-175`, no non-test callers), `SessionAnalyticsBuilder.displayNameKey`+`displayName` (`analysis/SessionAnalyticsBuilder.kt:~112-140`), `app/.../adapters/FeedbackListAdapter.kt:~66-77` (`labelRes`), `FeedbackExplanationCatalog.TABLE` (`feedback/FeedbackExplanationCatalog.kt:105-`, runtime-crash trap). Plus `LiveTrainingController.mapMetricToCorrectionType` (`app/.../pose/LiveTrainingController.kt:~114-127`), `CorrectionTypeAvailability.RTM` (`models/CorrectionTypeAvailability.kt`), chips: `TrainingUIController.kt:~38-50` + `layout_drill_menu_content.xml` (chip_elbow_bend at ~:451), `FeedbackFragment.kt:~66-78` + `fragment_feedback.xml` (~:261). Enabled-setting default is true per type (`SettingsManager.kt:69-71`), no migration needed.
- Snapshot slots: the live rep carries `windupKeypoints` ("start" slot) and `endKeypoints` (`endFrame`, "end" slot) (`LiveDrillSession.kt:~210-220`, `RepEvent` ~:284-300, consumed at `LiveTrainingController.kt:~488-492`). There is no finish keyframe in `RepEvent`.
- Editor: `ExerciseEditorActivity.advancedRows` (`:79-88`, 7 rows) + `activity_exercise_editor.xml` rows (elbow strike ~:343, elbow finish ~:515); codec `util/PerPhaseTargetsCodec.kt` passes unknown keys through unchanged.
- Migration pattern: `util/SeededDrillsPolicy.kt:68-118` (`reseedBands` = per-metric "equal to old default -> new default or remove", skips keys absent from the stored row), `TTCoachApplication.kt:80-135`, `SettingsManager.kt:39-45` (flags v2..v4).

**Contradictions / gaps with the decisions (flagged, not changed):**
1. **D9 is incomplete.** Existing personal baselines also hold `knee_bend`/`torso_lean`/`shoulder_angle`/`follow_through_angle_2d` stats measured at the OLD frames; after Task 1 live values come from different frames, so a stale baseline cues against the wrong reference. Missing-new-keys is not the only problem. Needs a ruling (see Open questions).
2. **D7 "keep the old sets": `reseedBands` cannot ADD keys** (it skips keys absent from the stored row to respect blanked rows), so `elbow_windup`/`elbow_work` would never reach installed rows via the v3/v4 pattern. Task 4 adds a separate add-if-absent step for these two keys (new keys never existed, so absent = never set).
3. D1 says "match the probe" but the probe's contact speed uses raw aspect ratio, not `xScale` (`KeyFrameStabilityProbe.kt:86-94`). `finishFrame` takes `xScale` (same as every other 2D geometry call); the argmax is practically unaffected. Task 1 test pins a synthetic case, Task 3 compares against probe numbers.
4. D2 says `PEAK_KEYS + DERIVED_KEYS == ALL_KEYS`-style structure no longer holds (`DrillMetricsKeysTest.kt:18,23`); Task 1 restructures key groups.
5. `BaselineDeriver` 2σ exclusion (any-key) is symmetric; a high `elbow_work` (good) rep can be excluded from a personal baseline like any outlier (L-54 class). Not changed; noted.

## Task 1: Key frames, single extraction function, new keys, one-sided policy, precision, sanity

**Files**
- `drill/StrokeKeyFrames.kt` (add `contactFrame`/`finishFrame`, below `windupFrame` :27-43).
- NEW `drill/KeyFrameMetrics.kt` — `object KeyFrameMetrics { fun extract(frames, stroke, handedness, xScale, intervalMs, minScore = AngleCalculations2D.DEFAULT_MIN_SCORE): Map<String, Double> }` returning the 6 key-frame keys (omitted when null). Internals: `windup = StrokeKeyFrames.windupFrame(...)`, `finish = StrokeKeyFrames.finishFrame(...)`; `sampleAt(frame, specs)` = per frame in `max(0,f-1)..min(lastIndex,f+1)` call `MovementMetrics.extractAtFrame` (score-gated + sanity-bounded per frame), median of non-null via `SignalMath.median` (`analysis/SignalMath`). `elbow_work = elbowW - elbowF` only if both non-null.
- `drill/DerivedMetrics.kt` — keep ONLY `stroke_speed` + `coil_ratio` (remove the endFrame follow-through block :31-38).
- NEW wrapper `drill/StrokeMetrics.kt` — `object StrokeMetrics { fun compute(frames, stroke, handedness, xScale, intervalMs, minScore=...) = KeyFrameMetrics.extract(...) + DerivedMetrics.merge(...) }`; this is the single call replacing the expression at `DrillRepProcessor.kt:46-47`, `MovementCalibrator.kt:76-80`, `MovementAnalyzer.kt:108-110` (keep the `definition` param; `MovementAnalyzer` still passes `definition::precisionFor`).
- `drill/CoreMetricSpecs.kt` — add `ELBOW_WINDUP` spec (key `elbow_windup`, `PRECISE_DEGREES`, bounds `20.0..170.0`, same `AngleCalculations2D.elbowAngle` extractor). Leave `ALL` (4 specs incl. `elbow_angle`) and `FOLLOW_THROUGH` untouched (viewer/legacy/harness users). KeyFrameMetrics extracts with `[ELBOW (from ALL), ELBOW_WINDUP-keyed value, SHOULDER, KNEE, TORSO, FOLLOW_THROUGH]` by key: elbow value at WINDUP is stored under `elbow_windup`, at FINISH under `follow_through_angle_2d`; shoulder at FINISH; knee/torso at WINDUP.
- `drill/SanityBounds.kt:14-15` — include `ELBOW_WINDUP` (and `FOLLOW_THROUGH`) specs in the bounds map; `elbow_work` deliberately has no bound.
- `drill/DrillMetrics.kt:39-49` — add `METRIC_ELBOW_WINDUP="elbow_windup"`, `METRIC_ELBOW_WORK="elbow_work"`; `KEYFRAME_KEYS = [knee_bend, torso_lean, shoulder_angle, elbow_windup, elbow_work, follow_through_angle_2d]`; `DERIVED_KEYS = [stroke_speed, coil_ratio]`; `ALL_KEYS = KEYFRAME_KEYS + DERIVED_KEYS` (8); keep `PEAK_KEYS` (the 4 legacy peak keys, doc "legacy/viewer; not coaching") so `CoreMetricSpecsTest:22` stays green; `extractAtPeak/extractAtFrame` unchanged.
- `drill/MetricPrecision.kt:16-22` — add the two new keys to `preciseKeys`; drop nothing (`elbow_angle` stays precise).
- NEW single-source policy in `drill/CueSidePolicy.kt` — `object CueSidePolicy { val LOWER_ONLY: Set<String> = setOf(elbow_windup, elbow_work); fun allows(metricKey, direction): Boolean = !(metricKey in LOWER_ONLY && direction == TOO_HIGH) }`. Read by `DrillFeedbackEngine.evaluateRep` right after `direction` is computed (drop the cue; `continue`). No other place converts deviation to cue (verified).
- `drill/DrillFocus.kt:30-45` — ARM = `[elbow_windup, elbow_work, follow_through_angle_2d, stroke_speed]` (replace `elbow_angle`); update `DrillFocusTest`.
- `drill/ShippedBaselines.kt` — add `FOREHAND_PROTOCOL_BANDS_V5` = verbatim copy of the current `FOREHAND_PROTOCOL_BANDS` (the previously shipped set, for the Task 4 migration). Do NOT change `FOREHAND_PROTOCOL_BANDS` in this task.

**Tests first (JVM)**
- `commonTest/.../StrokeKeyFramesTest.kt`: `finishFrame` on a synthetic stroke: wrist speed peak at p, 3-frame-smoothed argmax within `[p, min(end, p+250ms)]` (use a 34 ms and a 17 ms interval, non-uniform timestamp case), wrist y minimum after contact picked, wrist y minimum BEFORE contact ignored, low-score wrist frames skipped, fallback = contact when no frame qualifies, `end` capped at `frames.lastIndex`.
- NEW `commonTest/.../KeyFrameMetricsTest.kt`: synthetic skeleton with known elbow 160° at wind-up, 80° at finish -> `elbow_windup=160`, `follow_through_angle_2d=80`, `elbow_work=80`; a rep where elbow opens (windup 90, finish 120) -> `elbow_work=-30` is PRESENT (D6); null windup elbow (wrist score 0.1 at all 3 frames) -> `elbow_windup` and `elbow_work` absent, `follow_through_angle_2d` present; ±1 frame median rejects one junk frame; shoulder is read at FINISH not WINDUP; knee/torso at WINDUP; out-of-bounds elbow sample (10°) dropped before the difference.
- `commonTest/.../DerivedMetricsTest.kt`: update — no `follow_through_angle_2d` from `merge`; speed/coil unchanged (existing coil/speed cases stay).
- NEW `CueSidePolicyTest` + `DrillFeedbackEngineTest`: `elbow_work` below band min -> TOO_LOW cue; above band max (or `ConsistencyRule` high side, baseline with mean/std) -> NO cue; `knee_bend` above still cues (control); same for `elbow_windup`.
- `MetricPrecisionPolicyTest`: both new keys PRECISE_DEGREES; `CoreMetricSpecsTest`: `ELBOW_WINDUP` bounds 20..170; `SanityBounds.isSane("elbow_work", -40.0)` true.
- `DrillMetricsKeysTest.kt:18,23,34`: `ALL_KEYS.size==8`, `ALL_KEYS == KEYFRAME_KEYS + DERIVED_KEYS`, `elbow_angle !in ALL_KEYS`, `PEAK_KEYS.size==4`.
- Parity (must stay green with no edits): `LiveBatchRepParityTest`, `LiveDrillSessionDedupTest`, `VisionBackendParityTest`, `LiveDrillSessionHandednessTest`, `LiveDrillSessionPlacementGuardTest`, `RepWindupSnapshotTest`, calibration tests in `commonTest/.../DrillCalibratorTest` (`:72` asserts `elbow_angle in baseline.metricStats` -> change to `elbow_windup`).

**Existing assertions on `elbow_angle` numbers that must change (and why — the key left the coaching set, so it is no longer produced by `StrokeMetrics.compute`):**
- `jvmTest/.../ForehandDriveEndToEndTest.kt:80-115` (shifts the elbow baseline +30 and expects TOO_LOW cues with degrees, 2 tests) — re-point to `follow_through_angle_2d` (still a two-sided, measured, precise key; shift sign/direction logic is unchanged).
- `jvmTest/.../LiveDrillSessionParityTest.kt:38-41`, `LiveDrillSessionStabilityTest.kt:48-51` — same re-point (they inject an elbow shift into the real baseline).
- `jvmTest/.../ShippedBaselinesTest.kt:12,30,39,58-59` — iterate `ALL_KEYS` against `FOREHAND_ANDRII`/`defaultBands()`; the Andrii baseline has no `elbow_windup`/`elbow_work`, and `protocolDefaultBands()` is still the old set until Task 4: relax these to the keys present (temporary `// restored in Task 4` for line 59: expected = `ALL_KEYS - coil - {elbow_windup, elbow_work} + elbow_angle`).
- `commonTest/.../MovementMetricsTest`, `DrillMetricsTest`, `CoreMetricSpecsTest`, `MovementDefinitionTest` assert `elbow_angle` on `extractAtPeak`/specs, which are untouched -> stay green.
- `app/src/test/.../LiveTrainingControllerTest.kt:23-26,120,129` (ELBOW_BEND mapping) — changed in Task 2 (not compiled against shared keys; leave until then).
- Harnesses (`ProtocolBandsDerivationHarness`, `CalibrationDiagnosticsHarness`, `MetricSpreadDumpTest`, `FrameRateSensitivityHarness`) compile unchanged (they call `extractAtPeak`); only their printed content is stale — updated in Task 3.

**Verify**
```
./gradlew :shared:jvmTest > tmp/gradle.log 2>&1; grep -E "FAILED|BUILD|e: " tmp/gradle.log
./gradlew :app:compileDebugKotlin > tmp/gradle.log 2>&1; grep -E "BUILD|e: " tmp/gradle.log   # CorrectionType untouched here; must still compile
```
Expect `BUILD SUCCESSFUL` and the parity classes above green.

**Commit:** `feat: key-frame metric sampling (wind-up/finish), elbow_windup + elbow_work keys, lower-only cue policy`

## Task 2: CorrectionType, messages, voice, explanations, chips, snapshots

**Files**
- `models/CorrectionType.kt` — add `ELBOW_WINDUP` (after `ELBOW_BEND`; comment RTM-only).
- `models/CorrectionTypeAvailability.kt` — `RTM` += `ELBOW_WINDUP` (8 entries); LEGACY untouched. Update `CorrectionTypeAvailabilityTest` (RTM size 8, LEGACY unchanged).
- `app/.../pose/LiveTrainingController.kt:~114-127` — `"elbow_work" -> ELBOW_BEND`, `"elbow_windup" -> ELBOW_WINDUP`; remove the `"elbow_angle"` arm (falls to GENERAL). Update KDoc.
- The 5 exhaustive `when`s: `feedback/SnapshotGeometry.highlightFor` (:93; ELBOW_WINDUP = same `Triple(SHOULDER_R, ELBOW, WRIST)` arc as ELBOW_BEND :114), `feedback/StrokeSnapshotSelector.snapshotFrameFor` (:164-175; add ELBOW_WINDUP to the `contactFrameIndex` group with ELBOW_BEND; legacy 3D, no 2D callers — update KDoc :159), `analysis/SessionAnalyticsBuilder.displayNameKey` (`"focus_elbow_windup"`) + `displayName` (`"elbow at wind-up"`), `app/.../adapters/FeedbackListAdapter.labelRes` (`R.string.live_fb_elbow_windup`).
- **Runtime-crash trap:** `feedback/FeedbackExplanationCatalog.TABLE` — add `ELBOW_WINDUP` EN+UA and REWRITE `ELBOW_BEND` EN+UA (it currently says "elbow bend at contact vs your usual": now "how much your elbow closes between wind-up and finish; low = the arm stays open, forearm not working"). Titles: "Elbow work"/"Робота ліктя", "Elbow at wind-up"/"Лікоть на замаху". Add a test asserting `TABLE` has both languages for every `CorrectionType` in `CorrectionTypeAvailability.RTM`.
- Strings: `values/strings.xml` + `values-uk/strings.xml` — `correction_elbow_bend` (relabel "Elbow work"/"Робота ліктя"), NEW `correction_elbow_windup`, `live_fb_elbow_bend` (relabel), NEW `live_fb_elbow_windup`, `focus_elbow_bend` (relabel), NEW `focus_elbow_windup` ("Elbow at wind-up"/"Лікоть на замаху").
- Chips: NEW `chip_elbow_windup` in `layout_drill_menu_content.xml` (copy the `chip_elbow_bend` block ~:451, text `@string/correction_elbow_windup`) and `fragment_feedback.xml` (~:261); register in `TrainingUIController.correctionChipPairs` (:~38-50) and `FeedbackFragment.correctionChips` (:~66-78). `setCorrectionChipsForPath` already filters by `CorrectionTypeAvailability` — no change.
- On-screen text: `drill/CoreMessageTemplates.kt` — add TOO_LOW EN/UA for `elbow_windup` ("Open your elbow more in the backswing" / "Розкривай лікоть на замаху") and `elbow_work` ("Use your forearm more" / "Активніше працюй передпліччям"); TOO_HIGH relies on the existing fallback (unreachable by D4).
- Voice: `poses_viewer/src/drill2d/voiceStyle.ts` — add `'elbow_windup' | 'elbow_work'` to the `MetricKey` union (:12-14) and a `cues` entry in all 6 phrase sets (PLAYFUL/EFFICIENT/STRICT x EN/UK; `cues` blocks start at :77,:113,:150,:186,:223,:259): `down` = the D5 text (identical across the 3 styles — see Open questions), `up` = same string (unreachable, required by the both-directions test). Do NOT add to `VOICE_METRIC_KEYS` (:23-25). Port VERBATIM into the 6 `VoicePresetCatalog` presets (`drill/VoicePresetCatalog.kt`) and update the KDoc key list (:22-31).
- Tests: `VoicePresetCatalogTest` exact-string cases for both new keys (EN+UK, TOO_LOW) + the existing all-keys test; `LiveTrainingControllerTest` (`elbow_work`->ELBOW_BEND, `elbow_windup`->ELBOW_WINDUP, `elbow_angle`->GENERAL; fix lines 23-26,120,129 to use `elbow_work`); `SnapshotGeometryTest`/`StrokeSnapshotSelectorTest` for ELBOW_WINDUP; `FeedbackMessageCatalogTest` (:19) green; viewer `voiceStyle.test.ts`.
- **Snapshot decision (D8, minimal):** wind-up = the existing "start" slot (`windupKeypoints`, already the wind-up apex), so ELBOW_WINDUP needs only the highlight. For ELBOW_BEND (work) the "end" slot is `endFrame`, which the probe measured close to FINISH (elbow gap 1.3 vs 2.3 deg) — highlight only, no new `RepEvent` field. Exact finish frame in the snapshot = out of scope pending ruling (Open questions).
- Missing-clip fallback report: the new phrases are absent from `app/src/main/assets/voice/*/manifest.json`, so `PresetVoiceController.speak` -> `lookup` returns null -> `speakTts(phrase)` (`PresetVoiceController.kt:107-127`). Record this in the commit body; recording clips is an offline step outside this plan.

**Verify**
```
./gradlew :shared:jvmTest --tests "*VoicePresetCatalogTest" --tests "*CorrectionTypeAvailabilityTest" --tests "*SnapshotGeometryTest" --tests "*StrokeSnapshotSelectorTest" --tests "*FeedbackMessageCatalogTest" --tests "*MessageTemplatesTest" --tests "*FeedbackExplanationCatalogTest" > tmp/gradle.log 2>&1; grep -E "FAILED|BUILD|e: " tmp/gradle.log
./gradlew :app:testDebugUnitTest --tests "com.ttcoachai.pose.LiveTrainingControllerTest" --tests "com.ttcoachai.managers.TrainingStateManagerTest" --tests "com.ttcoachai.db.SessionAnalyticsConvertersTest" --tests "com.ttcoachai.util.RepCarouselDataSourceTest" > tmp/gradle.log 2>&1; grep -E "FAILED|BUILD|e: " tmp/gradle.log
./gradlew :app:assembleDebug > tmp/gradle.log 2>&1; grep -E "BUILD|e: |error:" tmp/gradle.log
cd poses_viewer && npx vitest run src/drill2d && npx tsc -b --noEmit
```

**Commit:** `feat: ELBOW_WINDUP correction type, elbow-work labels/explanations/chips, voice phrases (TTS fallback until clips recorded)`

## Task 3: Band derivation report — STOP for user approval (nothing committed except the harness)

**Files**
- `jvmTest/.../drill/ProtocolBandsDerivationHarness.kt` — it already runs each clip through the live calibration path (`MovementCalibrator`, per-rep yaw gate, BaselineDeriver 2σ) and prints per-metric pooled tables (`printTable`). With Task 1 it now automatically derives at the new frames; extend the output: (a) print all 8 keys incl. `elbow_windup`, `elbow_work`; (b) for the two lower-only keys also print pooled mean, σ, min, mean−2σ and the 5th-percentile, plus per-clip means (video_3 vs video_4 differ ~20° on wind-up elbow — `tmp/keyframe_metric_stability.md` §Elbow work); (c) print, per metric, old FOREHAND_PROTOCOL_BANDS side by side; (d) print the number of reps surviving the 2σ any-key exclusion with vs without the two new keys (the exclusion is symmetric, caveat 5 above).
- Optionally cross-check numbers against the probe (`KeyFrameStabilityProbe`) values for video_3/video_4 (WINDUP/FINISH_Y, tolerance a few degrees; differences expected from `xScale`-vs-aspect and ±1-frame vs ±70 ms windows).

**Tests / run (no assertions; print-only harness, skips when property absent)**
```
./gradlew :shared:jvmTest --tests "*ProtocolBandsDerivationHarness" -Pttc.bands.json=Videos/video_3/video_3_poses_mediapipe_lite_i17.json,Videos/video_4/video_4_poses_mediapipe_lite_i17.json -i > tmp/bands.log 2>&1; grep -E "metric \||^[a-z_]+ \|" tmp/bands.log
```
(If the `_i17.json` exports are missing, regenerate with `scripts/poses/export_poses_mediapipe.py <video> --model lite --interval 17` per CLAUDE.md.)

**STOP.** Report to the user: the table (mean/σ/mean±2σ, n kept, per-clip means), proposed bands, and the lower bounds proposed for `elbow_windup` and `elbow_work`, explicitly noting video_3 (bent backswing, work 48) vs video_4 (work 76) so a minimum like mean−2σ may flag 100% of one clip. Do NOT edit `ShippedBaselines.FOREHAND_PROTOCOL_BANDS`. Proceed to Task 4 only with the user's approved numbers.

**Commit (harness only):** `chore: print key-frame protocol band derivation for approval (no bands committed)`

## Task 4: Approved bands, open-max band support, v5 migration, editor/codec

Inputs: the user-approved band numbers from Task 3 (the implementer must not invent them).

**Files**
- `drill/ShippedBaselines.kt:38-74` — `FOREHAND_PROTOCOL_BANDS` := approved 8-key map (no `elbow_angle`; `coil_ratio` absent as before; the two lower-only keys use an OPEN max: `lo..Double.POSITIVE_INFINITY`); `FOREHAND_PROTOCOL_BANDS_V5` (added in Task 1) stays as the "previous default" for migration; update KDoc (v5 provenance, shoulder/knee user overrides retired: "set at the old peak, invalid"). Restore `ShippedBaselinesTest:59` to `ALL_KEYS - coil`.
- Open-max support (minimal): 
  - `drill/BandBaselineSynthesizer.fromBands`: if `hi.isInfinite()` -> `mean = lo`, `std = DrillFeedbackEngine.DEFAULT_RANGE_SEVERITY_SCALE_DEGREES / 2` (constant `OPEN_MAX_SIGMA`), `max = lo`; finite bands unchanged. Test in `BandBaselineSynthesizerTest`: open band yields finite std, cue severity = |delta|/OPEN_MAX_SIGMA; finite round-trip tests still green.
  - `app/.../util/PerPhaseTargetsCodec`: `encode` writes JSON `null` (`JSONObject.NULL`) for an infinite max; `parse` maps a null/missing second element to `Float.POSITIVE_INFINITY`; non-lower-only keys with a null max are dropped (silent). Keep the legacy map (`knees · strike`, `torso tilt · strike`). **`elbow_angle` must not be remapped**: add a test that `{"elbow_angle":[35,70]}` parses to key `elbow_angle` only (no `elbow_windup`/`elbow_work`/`follow_through_angle_2d`), and update `PerPhaseTargetsCodecTest:40-42` accordingly (stale key is passed through and is simply never measured -> silent). Note the pass-through means old blobs keep a dead `elbow_angle` entry; the seeded-row migration below removes it.
  - `app/.../ui/ExerciseEditorActivity.kt:340-351`: for keys in `CueSidePolicy.LOWER_ONLY`, a blank "to" field is valid (encode as open max); other rows keep both-fields-required. `decodeAdvancedTargets` (:353-367): infinite max -> blank "to" field.
- Editor rows -> 8: `advancedRows` (`ExerciseEditorActivity.kt:79-88`): replace the `ELBOW_ANGLE` row with `elbow_windup` and `elbow_work` rows, retarget the "finish" row semantics (`follow_through_angle_2d`) and shoulder to FINISH; add 2 row blocks in `activity_exercise_editor.xml` (copy the elbow-strike block ~:343-365; new ids `et_elbow_windup_from/to`, `et_elbow_work_from/to`, lower-only rows hint "min only"); strings EN+UA in `values/strings.xml` / `values-uk/strings.xml` (`exercise_editor_row_elbow_windup` "Elbow · wind-up (°)" / "Лікоть · замах (°)", `exercise_editor_row_elbow_work` "Elbow work (°)" / "Робота ліктя (°)"; relabel the shoulder/knee/torso/finish rows to name their frame: shoulder "· finish", knee/torso "· wind-up"). Also update the per-row labels `exercise_editor_row_elbow_strike` (remove or repurpose).
- v5 migration (same pattern as v3/v4): `util/SeededDrillsPolicy.kt` — `shouldReseedV5(v5FlagSet)`; new `fun addMissingBands(existing: List<CustomDrillEntity>, newKeys: Map<String, Pair<Float,Float>>)` that adds the two new keys ONLY if absent from the stored row's parsed JSON (never set before, so absent = not a blanked row), plus the standard `reseedBands(old=V5 set, new=approved set)` which already handles: stored value equal to the old default -> new default, key absent from the new set -> removed (`elbow_angle`), user-edited values untouched. Wire in `TTCoachApplication.kt:~118-130` (after the v4 block; call `reseedBands` then `addMissingBands`; add `settingsManager.setDrillsSeededV5(true)` to the flag block ~:131-135) and `SettingsManager.kt:44-45` (`isDrillsSeededV5`/`setDrillsSeededV5`, key `"seeded_drills_v5"`). Note: fresh installs/DB wipes already seed `protocolDefaultBands()` (`TTCoachApplication.kt:85`), no change.
- `TrainingActivity.kt:170-187,229-233` and `DrillFocus` need no code change beyond Task 1; verify a lower-only open band flows through `DrillReferenceResolver.resolveMetricBands` -> `applyRangeOverrides` -> `RangeRule(max=+Inf)` (add a `BaselineRuleFactoryApplyRangeOverridesTest` case).
- If the user rules (Open question 1) to re-gate stale personal baselines: in `TrainingActivity.loadRtmBaseline()` treat a baseline lacking `elbow_windup` as stale -> existing calibration-required dialog. Not included unless approved.

**Tests first**
- `SeededDrillsPolicyTest` (existing pattern at :157-247): v5: row at old defaults -> new bands + the 2 added keys + no `elbow_angle`; user-edited shoulder band preserved; blanked knee preserved (key absent stays absent); a row already containing a (user-set) `elbow_work` is not overwritten by `addMissingBands`; flag `shouldReseedV5`; idempotent second run; open-max JSON round-trip through the codec inside a migrated row.
- `PerPhaseTargetsCodecTest`: open-max encode/parse round trip (`[min, null]`), legacy keys still map, `elbow_angle` not remapped.
- `BandBaselineSynthesizerTest`, `ShippedBaselinesTest` (protocol bands keys == `ALL_KEYS - coil`; lower-only keys have `endInclusive == +Infinity`), `DrillFeedbackEngineTest` end-to-end with `fromBands` open band: below min cues with finite severity, above never cues.
- `LiveDrillSession` smoke: `jvmTest` replay of a protocol clip with the new default bands — assert no NaN/Infinity severity in emitted cues.

**Verify**
```
./gradlew :shared:jvmTest > tmp/gradle.log 2>&1; grep -E "FAILED|BUILD|e: " tmp/gradle.log
./gradlew :app:testDebugUnitTest --tests "com.ttcoachai.util.PerPhaseTargetsCodecTest" --tests "com.ttcoachai.util.SeededDrillsPolicyTest" --tests "com.ttcoachai.util.DrillReferenceResolverTest" --tests "com.ttcoachai.pose.LiveTrainingControllerTest" > tmp/gradle.log 2>&1; grep -E "FAILED|BUILD|e: " tmp/gradle.log
./gradlew :app:assembleDebug > tmp/gradle.log 2>&1; grep -E "BUILD|e: |error:" tmp/gradle.log
```
(No device smoke in this plan; state "build + JVM verified only" in the commit body and Task 5 docs.)

**Commit:** `feat: key-frame protocol bands, open-max lower-only bands, 8-row editor, seeded_drills_v5 migration`

## Task 5: Docs

**Files**
- `CLAUDE.md` (repo root): update the "RTM correction taxonomy" table (8 rows: ELBOW_BEND -> `elbow_work`, new ELBOW_WINDUP -> `elbow_windup`, frames per metric, lower-only note, precision), the key-model bullet (`ALL_KEYS` 8; `StrokeMetrics.compute` = key frames + `DerivedMetrics.merge`, called from the 3 paths), "Per-path chips" (8), a new dated section "Key-frame metrics (shipped 2026-11-23)", and gotchas: (1) key-frame sampling replaces peak sampling for all 6 angle keys — never add a fourth hand-rolled copy; (2) lower-only keys live in `CueSidePolicy.LOWER_ONLY`, read by `DrillFeedbackEngine` only; (3) open-max bands (`+Infinity`) and the codec `null`; (4) `PerPhaseTargetsCodec` does NOT remap `elbow_angle`; (5) existing personal baselines are stale (per ruling). Update the "Open design question (L-58)" bullet and the "Adding a CorrectionType breaks 6 places" gotcha count if changed (now also 3 more touch points: `LiveTrainingController.mapMetricToCorrectionType`, chips, `CorrectionTypeAvailability`).
- `docs/DESIGN_LIMITATIONS.md:917-924`: re-status L-58 (RESOLVED for the 6 angle keys at WINDUP/FINISH; `stroke_speed` and `coil_ratio` still depend on peak/drive timing — keep that remainder OPEN); NEW `L-63` (next free after L-62) for what is left open: FINISH = min wrist y is unverified without ball data and is confounded by body rise/crouch; protocol bands from one subject (video_3 vs video_4 elbow work 48 vs 76); `elbow_work` fixed lower bound vs per-player baseline; `elbow_work` symmetric 2σ exclusion in calibration; stale baselines; recorded voice clips missing (TTS fallback); no device smoke.
- `docs/shipped-baseline-derivation.md` + `docs/shipped-baseline-derivation.uk.md`: new "v5 (key-frame)" section: frame definitions, the approved Task 3 table (mean/σ, kept reps, per-clip means), which bands are data vs user overrides, lower-only keys, the harness command; UK translation mirroring the EN section (same headings/numbers).

**Verify**
```
grep -n "elbow_work\|elbow_windup\|L-63\|StrokeMetrics" CLAUDE.md docs/DESIGN_LIMITATIONS.md docs/shipped-baseline-derivation.md docs/shipped-baseline-derivation.uk.md | head -40
./gradlew :shared:jvmTest > tmp/gradle.log 2>&1; grep -E "FAILED|BUILD" tmp/gradle.log
```
(CLAUDE.md is git-ignored? No — the repo root `CLAUDE.md` is committed; add by explicit path. The workspace-level `/Users/itsurkan/Dev/CLAUDE.md` indexes are not touched.)

**Commit:** `docs: key-frame metrics taxonomy, L-58 resolved + L-63, v5 band derivation (EN+UK)`

## Open questions for the controller

1. Stale personal baselines (contradiction 1): all existing baselines hold knee/torso/shoulder/follow-through stats from the old frames. Choose: (a) re-gate calibration when a baseline lacks `elbow_windup` (small `loadRtmBaseline` change, recommended), (b) bump the baseline lineage key, or (c) accept false cues until re-calibration (literal D9).
2. Voice phrasing: D5 gives ONE phrase per key; plan uses it identically in playful/efficient/strict (and as the unreachable `up`). Want distinct per-style wording?
3. Snapshot "end" slot for ELBOW_BEND: keep `endFrame` (plan) or add a `finishKeypoints` field to `RepEvent`/`addRepPoses` so the slot shows the exact FINISH frame?
4. Lower-bound derivation rule for the two open-max bands (mean−2σ vs 5th percentile vs user-picked) — decided at the Task 3 stop; note video_3 may sit below any pooled mean−2σ.
