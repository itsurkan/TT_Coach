# Shipped baseline derivation — ShippedBaselines.FOREHAND_ANDRII

Date: 2026-07-28

## Command

```
.venv/bin/python scripts/poses/export_poses_mediapipe.py Videos/andrii_1/andrii_1.mp4 --model lite --interval 17
```

`--interval 17` mirrors the committed full-fps `andrii_1_poses_rtm.json` fixture (source video
is 59.3 fps ≈ 16.86 ms/frame, rounded to 17 ms) — see "Derivation history" below for why this
replaced the script's `--interval` default of 100 ms. The flag accepts any integer (no
enforced minimum in `export_poses_mediapipe.py`'s argparse), so 17 was used directly.

Output: `Videos/andrii_1/andrii_1_poses_mediapipe_lite.json` (schema v2, COCO-17,
`intervalMs: 17`, 1106 frames, 1106 with pose detected — 720x1280, `videoDurationMs=18795`),
force-added to git per the `andrii_1_poses_rtm.json` precedent — `.gitignore` blocks
`/Videos/**` by default. Same path as the first pass — the export script overwrites in place,
so git tracks one file across both derivation passes.

## Derivation call

`DrillCalibrator.calibrate(sequence, drillType = "forehand_drive", createdAtMs = 1L,
handedness = Handedness.RIGHT, minRepCount = 3, cameraYawDeg = 0f)` — see
`ShippedBaselineDerivationHarness.kt` (unchanged between both derivation passes; only the
input JSON's `intervalMs` changed).

**Yaw gate deliberately relaxed**: real per-rep |yaw| on this footage runs **30.0°–90.0°**
across the 15 detected reps (median ≈43.5°), past the normal ~30° placement gate
(`CameraAngleEstimator` saturates at its 90° ceiling on this non-protocol footage, see
`docs/DESIGN_LIMITATIONS.md` L-25). `cameraYawDeg = 0f` treats fixture geometry as reference
for this one-time editorial derivation only — not a precedent for live sessions. (This
rationale and the measured yaw range are essentially unchanged between the 100ms and 17ms
derivation passes — yaw is a pre-stroke ready-stance read, insensitive to peak-frame phase.)

## Derivation history

**First pass (100ms interval, the script's default)** produced a strongly multi-modal
`elbow_angle` distribution (clusters at ~27–38°, ~70–100°, ~116–155° across the 15
`stationary` reps) that survived `BaselineDeriver`'s 2σ outlier exclusion almost untouched —
only 1 of the 4 high-cluster reps was excluded (via `coil_ratio`, not `elbow_angle` itself).
Initial hypothesis was recovery-swing contamination. Visual review of this pass's 15 peak-frame
PNGs (all 15 read by the derivation agent, 8 of the 15 independently re-read by the
orchestrator) overturned that: all 15 are the same genuine forehand family (consistent stance,
knee_bend, torso_lean, stroke_speed — `ForwardStrokeFilter` had already dropped the 6 real
recovery swings before this point), and the elbow spread co-varied with `shoulder_angle`
across reps rather than forming two cleanly-separated rep populations. That co-variation
pattern is the signature of **peak-frame phase jitter**, not two different movements:
`DrillMetrics.extractAtPeak`'s ±70ms median window is narrow relative to a 100ms sampling
interval, so which exact instant of the ~180ms forward swing gets sampled as "the peak" varies
rep to rep, and a forehand's elbow angle changes continuously through that window (well before
full extension near contact vs. already near contact). Manually excluding the high-elbow reps
would have hand-picked a phase mix rather than fixed the underlying sampling problem, and the
project's `shared/` convention already treats sampling-interval effects as a pipeline concern,
not an editorial one (see `StrokeDetector2D`'s own ms-based tuning windows, chosen specifically
to be fps-independent).

Compact record of this superseded pass's derived output (input to the diagnosis above):

```
repCount=11 excludedRepIndices=[0, 1, 6, 8] qualityScore=0.6695165073025089
"elbow_angle" to MetricStats(mean=71.64542215520686, std=39.114602922054395, min=27.338851928710938, max=119.0262680053711, sampleCount=11),
"shoulder_angle" to MetricStats(mean=39.125756523825906, std=21.13768114821029, min=10.877771377563477, max=70.30072021484375, sampleCount=11),
"knee_bend" to MetricStats(mean=175.5822615189986, std=3.2270200698360165, min=170.2755126953125, max=179.75291442871094, sampleCount=11),
"torso_lean" to MetricStats(mean=4.349920131943443, std=2.3482826393594873, min=1.4852596521377563, max=7.665465831756592, sampleCount=11),
"follow_through_angle_2d" to MetricStats(mean=122.67502000596788, std=47.786254229559475, min=62.71063995361328, max=169.2542266845703, sampleCount=9),
"stroke_speed" to MetricStats(mean=8.614285165613348, std=0.46126920336117117, min=7.65094518661499, max=9.282928466796875, sampleCount=11),
"coil_ratio" to MetricStats(mean=0.7931778187101538, std=0.17916409753423934, min=0.43392249941825867, max=1.1075656414031982, sampleCount=11),
```

**Fix: re-export at full temporal resolution** (`--interval 17`, matching the committed
full-fps `*_rtm.json` fixture convention) so `extractAtPeak`'s ±70ms window covers ~8 real
frames around the true peak instead of ~1, sampling the actual swing apex rather than
whichever 100ms bucket happened to land near it. Re-running the *unchanged* harness against
this new export tightened `elbow_angle`'s std from 39.1° to **29.9°** (mean 71.6°→64.5°) and
changed which/how-many reps the 2σ exclusion drops (`[0,1,6,8]`→`[0,11,12]`, `repCount`
11→12, `qualityScore` 0.670→0.741). The spread did not fully collapse to a single tight mode —
two reps (rep 7 at 120.0° and excluded rep 11 at 127.8°) still sit above 110° — but this is now
plausibly genuine per-rep contact-angle variation on non-protocol footage rather than a
sampling artifact, and one rep of the two (11) already gets excluded automatically. This is the
final, shipped derivation; the 100ms pass is kept here only as reproducibility history, not as
an alternate candidate.

## Rep selection (final — 17ms/full-fps pass)

- Raw detected: 22 · after ForwardStrokeFilter: 15 · after RepFilter: 15 (no further banding
  removal) · after LocomotionFilter (stationary): 15 · final kept (post 2σ exclusion): **12**
  · excluded as outliers: **[0, 11, 12]**.
- Visual verification (`visualize-pose` skill, peak frames): all 15 peak frames of this pass
  were **rendered** to `tmp/shipped_baseline_review/fullfps/rep_<i>_frame_<peakFrame>.png`, but
  only 3 were actually **opened and read** at full fps — reps 1, 7, and 11 (rep 7 independently
  re-opened by the orchestrator too) — targeted specifically at the two reps whose
  `elbow_angle` still sits above 110° (7 and 11) plus one low-elbow rep (1) for comparison. This
  pass does **not** repeat a fresh full 15-frame read; that full read was done once, on the
  100ms pass's PNGs (see "Derivation history" above), which show the same source video and
  camera framing — the inference that this pass's un-reopened frames share that same
  near-frontal setup rests on that same-source-video basis, not on a second independent look.
  Of the 3 frames actually opened: rep 11's peak frame visibly shows the racket swung out to
  the side at hip height with motion blur — a different swing phase than the "racket near face"
  pose seen in rep 1 and in most of the 100ms-pass frames — while rep 7's peak frame shows the
  racket up near the face, similar to the low/mid-elbow reps, despite its high numeric
  elbow_angle. Rep 11 is already excluded by the automatic 2σ pipeline; rep 7 remains in
  `metricStats` as a plausible real high-angle contact variant, not hand-patched out (per the
  brief's "one reproducible run" instruction).
- Deviation from pure automatic exclusion: **none** — the full-fps re-derivation replaced the
  need for it; no manual rep exclusion applied on top of `DrillCalibrator`'s own output.

## Numbers (final — 17ms/full-fps pass)

```
=== ShippedBaseline derivation: andrii_1 (MediaPipe-lite) ===
createdAtMs candidate (paste literal): 1785249184303
raw detected=22 forward=15 banded=15 stationary=15
rep[0] peakFrame=67 startFrame=29 endFrame=109 yaw=90.0 shoulder_angle=26.0, knee_bend=177.6, torso_lean=4.9, elbow_angle=32.9, follow_through_angle_2d=167.0, stroke_speed=11.2, coil_ratio=1.1
rep[1] peakFrame=145 startFrame=123 endFrame=183 yaw=41.3 elbow_angle=33.7, shoulder_angle=23.3, knee_bend=174.6, torso_lean=3.4, follow_through_angle_2d=166.3, stroke_speed=10.3, coil_ratio=2.3
rep[2] peakFrame=221 startFrame=204 endFrame=251 yaw=50.8 shoulder_angle=49.3, knee_bend=176.1, torso_lean=5.8, elbow_angle=101.9, follow_through_angle_2d=169.4, stroke_speed=10.5, coil_ratio=1.5
rep[3] peakFrame=289 startFrame=273 endFrame=326 yaw=49.2 shoulder_angle=29.0, knee_bend=176.7, torso_lean=3.7, elbow_angle=40.4, follow_through_angle_2d=167.7, stroke_speed=9.8, coil_ratio=1.0
rep[4] peakFrame=356 startFrame=342 endFrame=394 yaw=46.5 shoulder_angle=24.6, knee_bend=176.3, torso_lean=2.9, elbow_angle=37.5, follow_through_angle_2d=166.6, stroke_speed=9.7, coil_ratio=1.0
rep[5] peakFrame=424 startFrame=410 endFrame=438 yaw=43.7 shoulder_angle=34.2, knee_bend=172.4, torso_lean=2.8, elbow_angle=52.7, follow_through_angle_2d=67.5, stroke_speed=9.3, coil_ratio=0.9
rep[6] peakFrame=496 startFrame=470 endFrame=535 yaw=43.5 elbow_angle=52.2, shoulder_angle=39.1, knee_bend=173.3, torso_lean=3.4, follow_through_angle_2d=147.4, stroke_speed=10.0, coil_ratio=1.1
rep[7] peakFrame=572 startFrame=552 endFrame=606 yaw=45.7 shoulder_angle=42.3, knee_bend=176.9, torso_lean=2.4, elbow_angle=120.0, follow_through_angle_2d=157.2, stroke_speed=9.9, coil_ratio=1.6
rep[8] peakFrame=639 startFrame=616 endFrame=654 yaw=40.4 elbow_angle=74.1, shoulder_angle=40.2, knee_bend=169.6, torso_lean=6.0, follow_through_angle_2d=79.5, stroke_speed=9.8, coil_ratio=2.0
rep[9] peakFrame=710 startFrame=688 endFrame=728 yaw=42.5 elbow_angle=106.4, shoulder_angle=52.2, knee_bend=171.6, torso_lean=6.4, follow_through_angle_2d=59.2, stroke_speed=9.7, coil_ratio=1.5
rep[10] peakFrame=786 startFrame=761 endFrame=830 yaw=42.0 elbow_angle=69.5, shoulder_angle=44.4, knee_bend=176.6, torso_lean=2.9, follow_through_angle_2d=151.5, stroke_speed=10.1, coil_ratio=1.2
rep[11] peakFrame=856 startFrame=840 endFrame=873 yaw=40.5 elbow_angle=127.8, shoulder_angle=48.3, knee_bend=167.8, torso_lean=6.2, follow_through_angle_2d=54.8, stroke_speed=10.3, coil_ratio=2.1
rep[12] peakFrame=929 startFrame=913 endFrame=939 yaw=45.6 elbow_angle=91.8, shoulder_angle=51.9, knee_bend=170.3, torso_lean=10.4, follow_through_angle_2d=63.7, stroke_speed=11.7, coil_ratio=0.6
rep[13] peakFrame=1002 startFrame=988 endFrame=1041 yaw=30.0 elbow_angle=39.4, shoulder_angle=40.6, knee_bend=176.3, torso_lean=3.4, follow_through_angle_2d=166.7, stroke_speed=10.3, coil_ratio=1.0
rep[14] peakFrame=1071 startFrame=1058 endFrame=1084 yaw=36.2 shoulder_angle=36.1, knee_bend=176.3, torso_lean=2.7, elbow_angle=46.8, follow_through_angle_2d=88.6, stroke_speed=10.2, coil_ratio=0.8
=== Derived PersonalBaseline ===
repCount=12 excludedRepIndices=[0, 11, 12] qualityScore=0.7412837894387136
--- metricStats (paste into ShippedBaselines.FOREHAND_ANDRII.metricStats) ---
"elbow_angle" to MetricStats(mean=64.53417587280273, std=29.928821717007263, min=33.66743850708008, max=119.95394134521484, sampleCount=12),
"shoulder_angle" to MetricStats(mean=37.94060389200846, std=9.023364910517047, min=23.295503616333008, max=52.16059112548828, sampleCount=12),
"knee_bend" to MetricStats(mean=174.72368621826172, std=2.431677913758513, min=169.59434509277344, max=176.87957763671875, sampleCount=12),
"torso_lean" to MetricStats(mean=3.8143043319384256, std=1.3922928139415498, min=2.423185110092163, max=6.360828638076782, sampleCount=12),
"follow_through_angle_2d" to MetricStats(mean=132.2988166809082, std=44.34245701413729, min=59.16209411621094, max=169.4313201904297, sampleCount=12),
"stroke_speed" to MetricStats(mean=9.967092275619507, std=0.33454233928057225, min=9.307697296142578, max=10.531898498535156, sampleCount=12),
"coil_ratio" to MetricStats(mean=1.322065035502116, std=0.4782544112683285, min=0.7653630375862122, max=2.3219175338745117, sampleCount=12),
--- phaseDurationsMs (paste into ShippedBaselines.FOREHAND_ANDRII.phaseDurationsMs) ---
"forward_swing_ms" to MetricStats(mean=320.1666666666667, std=80.01117346213513, min=221.0, max=442.0, sampleCount=12),
"stroke_total_ms" to MetricStats(mean=828.75, std=230.27143074680762, min=442.0, max=1173.0, sampleCount=12),
```

`createdAtMs` candidate for Task B: `1785249184303` (this is the run whose numbers are pasted
into `ShippedBaselines.FOREHAND_ANDRII` — supersedes the 100ms pass's candidate).

All 7 `DrillMetrics.ALL_KEYS` have `sampleCount=12` in this pass (unlike the 100ms pass, where
`follow_through_angle_2d` had `sampleCount=9` due to 2 reps missing the value) — every kept rep
has a measurable value for every metric at full fps.

## Superseded — first-pass numbers (100ms interval, kept for reproducibility record only)

Command: `.venv/bin/python scripts/poses/export_poses_mediapipe.py Videos/andrii_1/andrii_1.mp4
--model lite` (no `--interval`, script default 100ms). Raw detected: 21 · forward: 15 ·
banded: 15 · stationary: 15 · kept: 11 · excluded: `[0, 1, 6, 8]` · `qualityScore=0.6695`. The
compact `metricStats`/`repCount`/`excludedRepIndices`/`qualityScore` block for this pass is
inlined in "Derivation history" above — this doc is self-contained; nothing needed for this
pass lives only outside it. **Do not paste these numbers into `ShippedBaselines.kt`**; use the
final (17ms) numbers above.

## Production default bands — protocol-derived (2026-11-22)

`ShippedBaselines.FOREHAND_PROTOCOL_BANDS` / `protocolDefaultBands()` replaced the Andrii-derived `defaultBands()` as the production seed and standard-mode fallback (The Andrii seeded drill (`custom_seed_forehand_andrii`) was retired the same day (its camera placement is wrong, so it is not a reference): fresh installs seed only `custom_seed_forehand_general`, and the v2 migration deletes the Andrii row regardless of edits. `FOREHAND_ANDRII` / `defaultBands()` remain for tests/harness only). Seeded drills are reseeded once (flag `seeded_drills_v2`) with a per-metric merge: a stored band is replaced only if it still equals the old default band for that metric (numeric compare, tolerance 1e-3); `coil_ratio` is removed in that case; user-edited or blanked metrics are left untouched.

- Clips (shot to the camera-placement protocol): `Videos/video_3` (9 kept reps) + `Videos/video_4` (8 kept reps); pooled n = 17. All reps |yaw| 2–7° (yaw not pinned).
- Export: `scripts/poses/export_poses_mediapipe.py <video> --model lite --interval 17` -> `Videos/video_N/video_N_poses_mediapipe_lite_i17.json`.
- Harness: `./gradlew :shared:jvmTest --tests "*ProtocolBandsDerivationHarness" -Pttc.bands.json=<a>,<b> -i` (commit 5fe7dad).
- Approved by the user 2026-11-22 ("Recommended").

| metric key | lo | hi | source |
|---|---|---|---|
| elbow_angle | 80.8 | 126.1 | pooled mean±2σ (103.45, σ 11.34) |
| shoulder_angle | 18.6 | 46.6 | pooled (32.58, 7.02) |
| knee_bend | 130.0 | 160.0 | editorial override, validated on the user's device (pooled was 117.6–165.9, mean 141.71, σ 12.08) |
| torso_lean | 26.0 | 43.7 | pooled (34.84, 4.40) |
| follow_through_angle_2d | 71.9 | 90.1 | pooled (81.03, 4.55) |
| stroke_speed | 3.44 | 6.27 | pooled (4.86, 0.71), torso-lengths/s |
| coil_ratio | — | — | no band: pooled lower bound was negative; low-confidence qualitative proxy, so the metric stays silent |

## v3 re-derivation after the vertical-rise direction vote (2026-11-22c)

**The v2 table above was derived with a wrong-direction forward set on video_3.** The then-current `ForwardStrokeFilter` (speed-dominance) kept video_3's dx<0 group, which is the FALLING recovery swings (measurement: `tmp/direction_feature_measurement.md`; ground truth dx>0 = forward, confirmed on frame strips and on the rendered peaks at 11.07 s / 18.51 s). The new session direction is decided first by the vertical-rise vote (wrist rise over 200 ms before + 150 ms after the speed peak, torso-normalised), with a per-stroke veto of dx-forward strokes whose own decisive vote falls; speed-dominance and head facing remain the fallback. Re-run of the same harness (`-Pttc.bands.json=video_3,video_4 _i17`): video_3 kept reps 9 -> 7, video_4 8 -> 8, pooled n = 15.

| metric key | lo | hi | source |
|---|---|---|---|
| elbow_angle | 83.50 | 122.88 | pooled mean±2σ (103.19, σ 9.85) |
| shoulder_angle | 18.6 | 46.6 | USER OVERRIDE, kept from v2 (data now: 18.60–59.52, mean 39.06, σ 10.23; video_3 drives sit at ~48°) |
| knee_bend | 130.0 | 160.0 | USER OVERRIDE, unchanged (data: 120.36–154.59, mean 137.48, σ 8.56) |
| torso_lean | 32.39 | 42.35 | pooled (37.37, 2.49) |
| follow_through_angle_2d | 71.22 | 89.98 | pooled (80.60, 4.69) |
| stroke_speed | 3.94 | 5.68 | pooled (4.81, 0.43) |
| coil_ratio | — | — | still no band (pooled 1.29, σ 1.24; lower bound negative) |

Installed rows migrate once (flag `seeded_drills_v3`, same per-metric merge as v2: a metric still equal to its v2 value within 1e-3 moves to the v3 value; edited or blanked metrics stay). v2 values are kept as `ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V2` for that comparison. Known open item: one extra start-of-clip stroke (video_4 RTM fixture, 2.52 s) now passes the direction filter; see DESIGN_LIMITATIONS L-62.

Direction-filter guards added after this derivation (same bands result): per-stroke veto of falling dx-forward strokes and an intensity rule (an abstaining stroke must reach 0.8 x the median decisive-drive speed); they drop video_4 RTM 2.52 s (confirmed not a stroke) and change batch counts S2 11 -> 9, run1 19 -> 18, video_2 3 -> 2; S2/run1 have no video so those drops are unverified by eye. See DESIGN_LIMITATIONS L-62.

## v4: knee_bend override 130–160 -> 120–155 (2026-11-22d)

User decision. A normal squat at 124–127° was cued "straighten up" under the old 130–160 override, while the re-derived data says 120.36–154.59 (mean 137.48, σ 8.56). The knee band is now 120–155: still a USER OVERRIDE (rounded, not the raw mean±2σ), but data-aligned. No other metric changes. Installed rows migrate once (flag `seeded_drills_v4`): the general row's `knee_bend` moves to 120–155 only if it still equals 130–160 within 1e-3; an edited band stays. The v3 set is kept as `ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V3` for that comparison; fresh installs seed v4 directly.


## v5: key-frame metrics (2026-11-25)

Angle keys are no longer sampled at the wrist-speed peak. Frames: WINDUP = backswing apex (hitting wrist farthest behind along the stroke's forward direction) for `elbow_windup`, `knee_bend`, `torso_lean`; FINISH = min wrist y for `shoulder_angle`, `follow_through_angle_2d`; `elbow_work` = elbow(WINDUP) − elbow(FINISH). `stroke_speed`/`coil_ratio` unchanged. Pipeline: live calibration path (per-rep yaw gate 30°, 2σ any-key exclusion), MediaPipe-lite i17, protocol clips `video_3` + `video_4` pooled; device sessions are a separate reference, never pooled. Harness: `./gradlew :shared:jvmTest --tests "*ProtocolBandsDerivationHarness" -Pttc.bands.json=<a>,<b>[,device:<path>] -i`. Kept reps: video_3 7/9, video_4 9/9 (pooled n = 16); the new keys change no exclusions.

| metric key | protocol mean | σ | mean±2σ | device mean (σ) | shipped band | source |
|---|---|---|---|---|---|---|
| knee_bend | 151.45 | 5.38 | 140.69–162.21 | 161.44 (6.20) | 140–165 | USER OVERRIDE |
| torso_lean | 32.40 | 2.75 | 26.91–37.90 | 16.98 (5.23) | 26.91–37.90 | protocol mean±2σ |
| shoulder_angle | 73.80 | 5.97 | 61.87–85.74 | 65.78 (6.97) | 62–86 | USER OVERRIDE |
| follow_through_angle_2d | 78.49 | 4.81 | 68.88–88.10 | 78.45 (8.26) | 68.88–88.10 | protocol mean±2σ |
| stroke_speed | 4.81 | 0.42 | 3.97–5.65 | 5.39 (0.78) | 3.97–5.65 | protocol mean±2σ |
| elbow_windup (lower-only) | 146.15 | 12.21 | min 121.74 (p5 125.27) | 160.66 (6.79) | min 150 | USER OVERRIDE |
| elbow_work (lower-only) | 67.66 | 15.99 | min 35.68 (p5 42.12) | 81.82 (11.54) | min 70 | USER OVERRIDE |
| coil_ratio | 1.26 | 1.20 | — | 1.39 (1.37) | none | qualitative |

Per-clip means: elbow_windup video_3 136.22 / video_4 153.88; elbow_work video_3 53.10 / video_4 78.99.

User overrides (2026-11-25): knee 140–165, shoulder 62–86, `elbow_windup` min 150, `elbow_work` min 70 — the user wanted strict elbow checks; note `elbow_work` 70 sits close to the user's own mean 82 and `elbow_windup` 150 vs own mean 161. The other bands are protocol mean±2σ. `elbow_windup` and `elbow_work` are **lower-only** (`CueSidePolicy.LOWER_ONLY`; open max = `+Infinity`, JSON `null`): too little bend/work is cued, more is never. Installed rows migrate once (flag `seeded_drills_v5`).

## v7: General drill, whole-stroke legs (2026-12-30)

**Correction (same day):** `video_3`, `video_4` and the own clip are forehand **topspin**, not drive (earlier sections call them drive clips). So the General drill is now a forehand topspin drill ("Forehand Topspin, low stance"), and this norm is one player's topspin. The drive norms are in [Forehand drive drill](#forehand-drive-drill-2026-12-30).

**Superseded for the General drill:** its limits now come from [the 85% rule](#narrow-built-in-drills-the-85-rule-2027-01-02); this set is the history of the big-swing drill.

`ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7`. The General drill now uses `movementProfile = "whole_stroke"`: `knee_bend` (front leg) and `torso_lean` are medians over the whole stroke, the other angle keys use the key frames of v5. Hip travel tolerance is 0.4 (was 0.8).

| metric key | band | source |
|---|---|---|
| knee_bend (front leg, whole stroke) | 122–143 | pooled mean ± 2 SD (132.5, SD 5.3), 33 strokes of three own side clips: `video_3` 17, `video_4` 9, one uncommitted clip 7 |
| torso_lean (whole stroke) | 16–40 | chosen, not derived |
| shoulder_angle | 62–86 | unchanged from v5 |
| elbow_windup (lower-only) | min 150 | unchanged from v5 |
| elbow_work (lower-only) | min 70 | unchanged from v5 |
| follow_through_angle_2d | 68.88–88.10 | unchanged from v5 |
| stroke_speed | none | no band, so no cue |
| shoulder_turn (lower-only) | min 33 | see [Shoulder turn bands](#shoulder-turn-bands-2026-12-30) |

Lean: the three clips give 33–42, four phone recordings of the same player mostly 17–25. The wide band catches only gross faults.

The previous set is kept as `FOREHAND_PROTOCOL_BANDS_V6` for the migration.

A lesson clip (PingSkills "Forehand Counterhit") was tried as a second built-in drill and is excluded from every shipped norm: one person, 9 strokes, about half slow motion, a different arm technique. On 7 own recordings that drill had 0 of 96 strokes without a cue, and it criticised 93 of 94 side-view strokes of other coaches. With the clip in place of the own third clip the knee band would be 122–142, so excluding it changes nothing there. Installed copies of its seeded row are deleted at app start.

Migration: only the seeded General row (`custom_seed_forehand_general`) that still has the profile `general`. The profile becomes `whole_stroke`; stored knee and lean bands are replaced even if edited (they described another leg and another moment); a blanked one stays blank; speed is dropped only if it is still the old default; other edits stay. User clones of the old General keep the old measurement (`general` profile). A drill id with no row gets the default bands with `ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE`.

Measured on 7 own side-view recordings (96–98 strokes, 9 of them deliberate leg faults), final code:

| | v6 | v7 |
|---|---|---|
| deliberate leg faults named | 4 of 9 | 9 of 9 |
| strokes without a cue | 17 of 98 | 47 of 96 |
| lean cue on the 52 other strokes of the four phone recordings | 52 | 14 |
| knee cue on 35–37 good strokes of three clips | 2 of 37 | 0 of 35 |

Limits: the lean band and partly the knee band were chosen on these same recordings, so expect worse on new ones. No phone run.

## Forehand drive drill (2026-12-30)

Two built-in drills, each with the norm of its own lessons only: "Forehand Drive, lower arm" (`FOREHAND_DRIVE_LOW_ARM_BANDS`) and "Forehand Drive, higher arm" (`FOREHAND_DRIVE_HIGH_ARM_BANDS`). `whole_stroke` profile, standard reference. The coaches differ by how high the upper arm is at the finish (shoulder angle, hip-shoulder-elbow): two lessons average 54–74°, one 82–103°.

**Superseded:** the derivation below (means and standard deviations, then widening) is kept as history; the current limits come from [the 85% rule](#narrow-built-in-drills-the-85-rule-2027-01-02).

Source: public lessons filmed from the side, MediaPipe-lite poses.

- Lower arm: `GLDK9kKicGc` (9 strokes) and `EmYKJLEgSxE` (9). Mean of the lesson means ± 2 × √(mean within-lesson variance + variance between lesson means).
- Higher arm: `lLsepKnpWOE` (23 strokes). Mean ± 2 SD.
- One tracking glitch per group (shoulder 16–17°) was dropped.
- Links only: the editor of these two drills lists the lessons (`LessonVideos`) and opens them on YouTube. No video is stored or embedded.

Check of the formula bands (3° dead zone): the lower-arm norm gives 18/18 clean on its own lessons and 0/23 on the other; the higher-arm norm gives 22/23 on its own and 0/18 on the other two. All 9 deliberate leg faults of the owner's recordings are outside both knee bands (`WholeStrokeStanceFixtureTest`).

Limits:

- The bands are narrow because they are the norm of two people, and of one person.
- 13 side strokes of five other lessons (`GUm9rq74sFE`, `GE5fJmiCJ8w`, `Q8wQ4nRIgog`, `Kj_fK8BFTvE`, `LeTQf7oD11k`; stroke type not checked): 1 passes the lower-arm norm, 12 pass neither.
- No recordings with arm mistakes, no phone run.

Where the data comes from and where it does not:

- The v7 topspin norm came only from the owner's recordings `video_3`, `video_4` and one uploaded clip (the General drill no longer uses it, see below). The 41 lessons with extracted poses were never part of v7.
- Of those 41 lessons only three have enough side-view drives. The rest show other camera sides, too few strokes, topspin or mixed strokes.
- To widen a group, add new side-view lessons only to the group whose shoulder angle they match.

Pooled fallback: `FOREHAND_DRIVE_BANDS` (all three lessons, 43 strokes: elbow_windup min 154, elbow_work min 43, follow_through 95–118, lean 8–27, knee 102–148, no shoulder, no shoulder_turn). No built-in drill uses it; it is only the default for a drill id with no row, where the technique is unknown.

## Shoulder turn bands (2026-12-30)

**Superseded:** the minimums of the built-in drills are now 59 (low stance), 38 (short swing), 51 (big swing), 32 (lower arm) and 51 (higher arm) by [the 85% rule](#narrow-built-in-drills-the-85-rule-2027-01-02); the derivation below is kept as history.

`shoulder_turn` ([L-66](DESIGN_LIMITATIONS.md)) is lower-only, so each band is a minimum with an open max. Minimum = mean of the per-clip medians − 2 robust SD, rounded; the SD covers the within-clip MAD × 1.4826 and the spread between clips.

| Drill | Strokes | Clips (median, degrees) | Minimum |
|---|---|---|---|
| Forehand Topspin (v7) | 34 | three own side clips (48, 50, 62) | 33 |
| Forehand Drive, lower arm | 18 | `GLDK9kKicGc` (40), `EmYKJLEgSxE` (29) | 17 |
| Forehand Drive, higher arm | 23 | three side scenes of `lLsepKnpWOE` (53, 54, 51) | 35 |
| Pooled fallback | | coaches' medians 29, 40, 53 | none |

- Dropped before computing: one non-stroke at the end of `video_4` (the player leaves the frame, 3°) and one stroke with a cut-off finish (20°).
- The pooled fallback stays silent: the technique is unknown and no single minimum fits all three coaches.
- Seeding: see [Installed rows](#narrow-built-in-drills-the-85-rule-2027-01-02) (`seeded_drills_v13`).

Check:

- On 178 side strokes of the owner's recordings and lessons (each clip judged by one topspin or drive minimum) the cue fired 3 times. None of the three was a complete stroke: the player leaving the frame, a finish cut off by the video, a slow arm movement without elbow bend.
- Simulated strokes from 3D points that finish as usual but do not turn back, phone exactly side-on: cued on every stroke (8 of 8, 6 of 6). With 30% of the usual turn also on every stroke; with 60% on 4 of 9 and 1 of 5.

## Narrow built-in drills: the 85% rule (2027-01-02)

A built-in drill trains one technique, so its limits are as narrow as possible. People in lessons make mistakes too, so not every stroke has to pass. Owner's rule (first 80%, raised to 85% the same day): **each limit holds on at least 85% of the strokes of every source video of the drill**. If a narrow limit cannot do that, split the drill or drop the video. Never widen. From 2027-01-01 to 2027-01-02 a common norm of five people and then widened limits were used; git history has them.

How one limit is computed:

1. Take the narrowest interval that contains at least 85% of the strokes of every source video, and of every scene of it with at least 10 strokes. For a lower-only value (only a minimum) take the highest minimum that does so.
2. Move it inwards by the cue deadband (3°, 5° for `shoulder_turn`), because the app is silent inside the deadband.
3. The limit is never narrower than the deadband on each side of its centre. Round outwards.

### Finish frame corrected first

The app took the finish from a frame after the fastest hand movement within 250 ms of the speed peak. When a player drops the arm quickly after the stroke, that movement is the drop, so a frame of the falling arm became the "finish": shoulder 50° and elbow 135° where the highest hand has 102° and 101°. The finish is now the highest hand between the speed peak and the end of the stroke. 48 of 474 side strokes of the lessons changed by more than 5°, in the low-stance lesson 4 of 37. The strokes used for the drives and the big-swing drill did not change. All numbers below use the corrected finish.

### Limits

All five drills use the `whole_stroke` profile and have no stroke speed. Degrees; "min" means lower-only.

| metric key | Topspin, low stance | Topspin, short swing | Topspin, big swing | Drive, lower arm | Drive, higher arm |
|---|---|---|---|---|---|
| shoulder_angle | 89–100 | 78–85 | 63–76 | 62–70 | 86–94 |
| follow_through_angle_2d (elbow at the finish) | 99–112 | 110–122 | 70–79 | 102–109 | 107–113 |
| elbow_windup | min 169 | min 149 | min 133 | min 152 | min 159 |
| elbow_work | min 60 | min 25 | min 57 | min 49 | min 49 |
| torso_lean (whole stroke) | 7–18 | 2–9 | 35–42 | 15–22 | 13–20 |
| knee_bend (front leg, whole stroke) | 103–120 | 133–140 | 126–137 | 124–138 | 111–118 |
| shoulder_turn | min 59 | min 38 | min 51 | min 32 | min 51 |

| Drill | Row id | Constant in `ShippedBaselines` |
|---|---|---|
| Forehand Topspin, low stance | `custom_seed_forehand_general` | `FOREHAND_TOPSPIN_LOW_STANCE_BANDS` (= `protocolDefaultBands()`) |
| Forehand Topspin, short swing | `custom_seed_forehand_topspin_short_swing` | `FOREHAND_TOPSPIN_SHORT_SWING_BANDS` |
| Forehand Topspin, big swing | `custom_seed_forehand_topspin_big_swing` | `FOREHAND_TOPSPIN_BIG_SWING_BANDS` |
| Forehand Drive, lower arm | `custom_seed_forehand_drive_low` | `FOREHAND_DRIVE_LOW_ARM_BANDS` |
| Forehand Drive, higher arm | `custom_seed_forehand_drive_high` | `FOREHAND_DRIVE_HIGH_ARM_BANDS` |

The pooled `FOREHAND_DRIVE_BANDS` (only for a drill id with no row) is not changed.

### Own strokes that pass

Share of strokes (percent) inside each limit, cue deadbands on. The last column counts the strokes with no cue at all.

| Drill and source | Strokes | shoulder | elbow finish | elbow wind-up | elbow work | lean | knee | turn | no cue |
|---|---|---|---|---|---|---|---|---|---|
| Low stance: `_D0FurWO_l0` at 3:11 | 22 | 86 | 90 | 90 | 95 | 100 | 86 | 95 | 14 of 22 |
| Low stance: `_D0FurWO_l0` at 3:33, the same coach | 15 | 86 | 86 | 86 | 86 | 86 | 86 | 86 | 6 of 15 |
| Short swing: `-KqSH_FC6o8` at 2:42 and 10:46, one coach, beginner lesson | 8 | 100 | 87 | 87 | 100 | 100 | 100 | 87 | 5 of 8 |
| Big swing: one uploaded clip of the owner | 9 | 88 | 100 | 100 | 100 | 100 | 85 | 88 | 6 of 9 |
| Big swing: `video_3` | 17 | 88 | 88 | 94 | 88 | 94 | 88 | 100 | 10 of 17 |
| Big swing: `video_4` | 10 | 100 | 100 | 100 | 100 | 100 | 100 | 100 | 10 of 10 |
| Lower arm: `GLDK9kKicGc` | 14 | 85 | 92 | 92 | 92 | 92 | 90 | 100 | 10 of 14 |
| Lower arm: `EmYKJLEgSxE` | 9 | 88 | 88 | 88 | 88 | 100 | 100 | 88 | 6 of 9 |
| Higher arm: `lLsepKnpWOE` | 30 | 86 | 86 | 96 | 93 | 96 | 86 | 86 | 18 of 30 |

Of 132 topspin strokes of other people, used before as a check, 1 passes low stance, 1 short swing and 0 big swing. A narrow limit describes one technique.

### Why the five-person norm was wide

It was the mean of five people, and the difference between people was added to its width. Medians per person (degrees):

| person | strokes | shoulder | elbow finish | elbow wind-up | elbow work | lean | front knee | turn |
|---|---|---|---|---|---|---|---|---|
| `_D0FurWO_l0` | 37 | 98 | 106 | 171 | 64 | 13 | 109 | 61 |
| `-KqSH_FC6o8` | 8 | 81 | 116 | 149 | 34 | 6 | 136 | 34 |
| `rWLPIFzyVkE` (a pupil) | 22 | 112 | 107 | 140 | 41 | 11 | 118 | 72 |
| `QIxLCvkzAUs` | 4 | 103 | 114 | 151 | 38 | 7 | 144 | 65 |
| `gww_YdavlUI` | 14 | 77 | 125 | 154 | 25 | 4 | 137 | 63 |

- `_D0FurWO_l0`: two scenes agree. It is the low-stance drill.
- `-KqSH_FC6o8`: two scenes agree. It is the short-swing drill.
- `rWLPIFzyVkE` dropped: the scenes disagree (lean 9 and 24, knee 106 and 127, elbow work from 14 to 44).
- `gww_YdavlUI` dropped: within one video the shoulder goes from 48 to 103 and elbow work from 12 to 58. It also looks like a re-upload of another coach's lesson on a third-party channel.
- `QIxLCvkzAUs` dropped: legs, lean and elbow are like the short swing, but the arm is higher (103 against 81) and the turn is 65 against 34. Four strokes are too few for a drill of its own.

### Sources and stroke filter

Public lessons and the owner's recordings, MediaPipe-lite poses, slow motion brought to real speed, repeated clips counted once. Topspin poses: `data/youtube_poses_topspin_2026-12-31/` on the branch of [PR #6](https://github.com/itsurkan/TT_Coach/pull/6).

Stroke filter: camera within 15° of side-on by the shoulders, full forward and upward swing, `elbow_work` >= 10, shoulder >= 45, turn >= 15, wrist speed 3.5–20 torso lengths/s, arm keypoint score >= 0.4. The filter cuts off the lowest values, so the minimums are partly set by it. Movements with `elbow_work` < 10 at the start or end of a recording are not strokes.

Left out: national-team players, strokes against backspin, strokes shown as mistakes or in pieces. The owner's recordings feed only the big-swing drill: their own topspin with a bigger swing, for honing the movement. "Bigger" means the elbow: 144–159° at the wind-up and 71–79° at the finish (medians of the three clips).

Links: the editor lists the lesson of each drill (`LessonVideos.FOREHAND_TOPSPIN_LOW_STANCE`, `FOREHAND_TOPSPIN_SHORT_SWING` and the two drive lists) for the `whole_stroke` drill and its clones. The big-swing drill has none. Links only: no video is stored or embedded.

### Installed rows

Flag `seeded_drills_v13`: in a built-in row or its `whole_stroke` clone, a band still equal to any earlier default moves to the new band. Edited and blank bands stay. The old default names of the General row are renamed to "Forehand Topspin, low stance"; a player's own name stays. The short-swing row is added once. Flags `seeded_drills_v11` and `v12` were removed: they existed only in test builds.

### Limits

- Each topspin drill is the norm of one person (37 strokes for low stance, 8 for short swing, 36 for big swing). A correct but different stroke gets cues.
- The limits were chosen on the same strokes they are counted on.
- Between the two scenes of the low-stance coach, limits made from one scene hold on only 46–100% of the strokes of the other (shoulder 46% and 86%, knee 66% and 63%). A new recording of the same person would pass less often than 85%.
- Seven limits at 85% add up: 28–46% of own strokes of a drill still get at least one cue (big swing 10 of 36, short swing 3 of 8, lower arm 7 of 23, higher arm 12 of 30, low stance 17 of 37).
- Leg faults are the one checked kind of mistake: `WholeStrokeStanceFixtureTest` checks that each of the five drills cues the nine deliberate leg faults of the owner's recordings.
- No recordings with arm mistakes, no phone run ([L-64](DESIGN_LIMITATIONS.md)).
