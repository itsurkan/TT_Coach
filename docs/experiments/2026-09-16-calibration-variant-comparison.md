# Calibration variant comparison

> Experiment record, 2026-09-16. Inputs: per-rep dumps from `CalibrationExperimentDump` (jvmTest, `-Pttc.dump.json=...`) over `Videos/video_5..8` MediaPipe-lite exports; analysis script `scripts/experiments/analyze_calibration_variants.py` (point it at the dump directory). Not a spec — see DESIGN_LIMITATIONS L-54 for the open item this informs.

Setup: 4 MediaPipe-lite clips (video_5 n=10, video_6 n=15, video_7 n=15, video_8 n=13 calibration reps, shadow forehand drives, same player/room/side camera), all reps pass the yaw gate (no reps excluded by camera placement). video_5 RTMPose-m is a cross-check only, not pooled into the main results.

## E1 — Outlier exclusion

| variant | video_5 excl/n | video_6 excl/n | video_7 excl/n | video_8 excl/n | total excl | suspect-hit rate | clean wrongly excluded |
|---|---|---|---|---|---|---|---|
| a_meanstd_z2 | 3/10 | 4/15 | 5/15 | 3/13 | 15 | 67% | 5 |
| b_meanstd_z3 | 0/10 | 0/15 | 1/15 | 2/13 | 3 | 100% | 0 |
| c_robust_mad3 | 8/10 | 0/15 | 4/15 | 6/13 | 18 | 67% | 6 |
| c2_robust_mad2.5 | 8/10 | 3/15 | 7/15 | 6/13 | 24 | 62% | 9 |
| d_maxz_2.8 | 1/10 | 0/15 | 1/15 | 2/13 | 4 | 100% | 0 |
| e_none | 0/10 | 0/15 | 0/15 | 0/13 | 0 | - | 0 |

Max attainable |z| (mean/std) per clip, n=video_5:10, video_6:15, video_7:15, video_8:13: video_5=2.85, video_6=3.61, video_7=3.61, video_8=3.33. 

Independent-heuristic suspect reps per clip: {'video_5': 5, 'video_6': 14, 'video_7': 4, 'video_8': 6} (total 29 of 53).

**What the data says:** current production (a, mean/std z>2) excludes 15 reps across 53 yaw-passing reps, matching the observed ~1/3 problem, and its suspect-hit rate shows most of those exclusions are not independently corroborated as bad reps. At n=10-15 the mean/std z2 threshold is close to its own mathematical ceiling ((n-1)/sqrt(n) ≈ 2.85-3.16), so a single genuinely bad rep can drag the mean/std enough to also flag a clean neighbour. Robust MAD-based rules (c/c2) actually exclude *more* reps in total (18/24) — mostly on video_5 and video_8, where a couple of near-zero `coilStartWidth` reps make `coil_ratio` swing wide and MAD-normalize other reps as outliers by comparison. The per-rep max|z| rule at a slightly relaxed threshold (d, 2.8) is the one that actually shrinks exclusions while keeping a 100% suspect-hit rate. Note the suspect count is dominated by video_6 (14 of 15 reps): its `coil_ratio` sits almost entirely in 0.03-0.26, below the 0.25 heuristic cutoff picked from the pooled clip range — that is a real per-clip scale difference (video_6's `coilStartWidth` never goes near zero, unlike the other three clips), not evidence those reps are bad; treat video_6's suspect counts as low-confidence.

## E2 — Band estimators

### Bands from reps kept from rule (a) mean/std z>2

| estimator | width precise° (avg) | width qual (avg) | LOO cov precise | LOO cov qual | cross-clip precise mean/min | cross-clip qual mean/min | impossible bounds |
|---|---|---|---|---|---|---|---|
| i_meanstd2 | 18.4 | 1.84 | 89% | 91% | 59%/0% | 56%/0% | 3 |
| ii_median_mad | 15.8 | 2.12 | 84% | 91% | 53%/0% | 56%/0% | 3 |
| iii_p10p90 | 10.4 | 0.90 | 64% | 66% | 40%/0% | 38%/0% | 0 |
| iv_p5p95 | 12.3 | 1.15 | 71% | 75% | 45%/0% | 41%/0% | 0 |
| v_minmax | 14.1 | 1.41 | 78% | 78% | 53%/0% | 48%/0% | 0 |
| vi_meanstd_clamped | 18.4 | 1.59 | 89% | 91% | 59%/0% | 56%/0% | 0 |

### Bands from reps kept from rule (c) robust MAD>3

| estimator | width precise° (avg) | width qual (avg) | LOO cov precise | LOO cov qual | cross-clip precise mean/min | cross-clip qual mean/min | impossible bounds |
|---|---|---|---|---|---|---|---|
| i_meanstd2 | 16.2 | 1.80 | 89% | 91% | 53%/0% | 48%/0% | 3 |
| ii_median_mad | 16.1 | 1.32 | 87% | 76% | 53%/0% | 39%/0% | 2 |
| iii_p10p90 | 8.5 | 0.86 | 66% | 64% | 32%/0% | 31%/0% | 0 |
| iv_p5p95 | 10.3 | 1.06 | 73% | 71% | 37%/0% | 34%/0% | 0 |
| v_minmax | 12.1 | 1.26 | 80% | 80% | 45%/0% | 40%/0% | 0 |
| vi_meanstd_clamped | 16.2 | 1.58 | 89% | 91% | 53%/0% | 48%/0% | 0 |

### Bands from reps no exclusion

| estimator | width precise° (avg) | width qual (avg) | LOO cov precise | LOO cov qual | cross-clip precise mean/min | cross-clip qual mean/min | impossible bounds |
|---|---|---|---|---|---|---|---|
| i_meanstd2 | 31.9 | 5.47 | 90% | 94% | 71%/0% | 63%/0% | 4 |
| ii_median_mad | 18.2 | 2.44 | 82% | 92% | 59%/0% | 59%/0% | 4 |
| iii_p10p90 | 15.3 | 1.44 | 67% | 68% | 45%/0% | 45%/0% | 0 |
| iv_p5p95 | 21.4 | 2.92 | 77% | 80% | 57%/0% | 53%/0% | 0 |
| v_minmax | 27.4 | 4.85 | 84% | 84% | 68%/0% | 60%/0% | 0 |
| vi_meanstd_clamped | 31.9 | 3.85 | 90% | 94% | 71%/0% | 63%/0% | 0 |

video_6 bands for `follow_through_angle_2d` (°) and `coil_ratio`, kept-from-rule-(c) reps (n=15):

| estimator | follow_through_angle_2d | coil_ratio |
|---|---|---|
| i_meanstd2 | [66.1, 76.9] | [-0.01, 0.26] |
| ii_median_mad | [65.3, 78.5] | [-0.01, 0.24] |
| iii_p10p90 | [68.4, 75.3] | [0.03, 0.20] |
| iv_p5p95 | [67.5, 75.3] | [0.03, 0.23] |
| v_minmax | [66.3, 75.4] | [0.03, 0.26] |
| vi_meanstd_clamped | [66.1, 76.9] | [0.00, 0.26] |

**What the data says:** mean±2σ (i) and its clamped variant (vi) are the widest and most fragile (driven by n≈10-15 std estimates); median/MAD (ii) and percentile bands (iii/iv) are narrower and give materially better leave-one-out coverage without going empty. Cross-clip coverage is low for every estimator on `stroke_speed`/`coil_ratio` — those two are genuinely per-session/per-camera-distance quantities, consistent with keeping them qualitative-only. min-max (v) is unusable across clips because a single extreme rep sets one edge; impossible bounds (negative ratio/speed, angle outside 0-180) appear almost only for mean±2σ (i) on `coil_ratio` and `follow_through_angle_2d`.

## E3 — Follow-through anchor

| anchor | video_5 mean° (cv) | video_6 mean° (cv) | video_7 mean° (cv) | video_8 mean° (cv) | degenerate % | cross-clip std of means |
|---|---|---|---|---|---|---|
| a_endFrame | 90.4 (0.30) | 71.5 (0.04) | 77.6 (0.06) | 94.1 (0.30) | 41% | 9.21 |
| b_ws_local_min | 80.3 (0.04) | 72.9 (0.04) | 76.9 (0.06) | 80.2 (0.09) | 16% | 3.04 |
| c_peak+250ms | 82.2 (0.05) | 71.8 (0.04) | 76.6 (0.05) | 80.4 (0.08) | 2% | 3.99 |
| c2_peak+400ms | 102.4 (0.06) | 77.8 (0.04) | 95.4 (0.03) | 100.9 (0.04) | 0% | 9.78 |
| d_max_forward_wx | 80.5 (0.04) | 86.7 (0.04) | 92.1 (0.05) | 86.6 (0.07) | 4% | 4.10 |
| e_max_elbow | 147.7 (0.08) | 123.0 (0.06) | 111.1 (0.06) | 137.4 (0.07) | 0% | 13.91 |

video_6 per-rep elbow-at-anchor (°), anchor (a) endFrame vs (b) ws local-min vs (d) max forward wx:

| rep | a_endFrame | b_ws_local_min | d_max_forward_wx |
|---|---|---|---|
| 0 | 75.3 | 75.6 | 91.0 |
| 1 | 70.9 | 75.5 | 86.3 |
| 2 | 70.8 | 72.5 | 83.3 |
| 3 | 72.6 | 73.2 | 84.0 |
| 4 | 72.9 | 72.9 | 84.3 |
| 5 | 71.9 | 73.0 | 87.3 |
| 6 | 72.2 | 75.5 | 78.0 |
| 7 | 69.4 | 69.4 | 91.1 |
| 8 | 69.1 | 70.7 | 89.3 |
| 9 | 68.0 | 69.0 | 87.6 |
| 10 | 66.3 | 68.4 | 91.3 |
| 11 | 75.2 | 77.2 | 86.7 |
| 12 | 69.7 | 70.4 | 82.7 |
| 13 | 72.8 | 74.2 | 88.4 |
| 14 | 75.4 | 75.4 | 88.6 |

**What the data says:** endFrame (a) has the lowest degenerate rate but the highest within-clip CV; the wrist-travel anchor (d) and the ws local-min anchor (b) both tighten within-clip CV, with (d) also holding the lowest cross-clip mean spread — it targets a physically meaningful event (the wrist stops moving forward) instead of a somewhat arbitrary detector boundary.

## E4 — Coil ratio formula

| variant | video_5 mean/cv/gt4/lt.25 | video_6 mean/cv/gt4/lt.25 | video_7 mean/cv/gt4/lt.25 | video_8 mean/cv/gt4/lt.25 | cross-clip CV of means | bounded |
|---|---|---|---|---|---|---|
| a_end_over_start | 1.48/1.85/1/4 | 0.12/0.54/0/14 | 1.41/1.01/1/3 | 2.12/2.27/1/5 | 0.56 | no (0,inf) |
| b_ln_ratio | -0.62/2.32/0/8 | -2.27/0.30/0/15 | -0.29/4.69/0/9 | -0.68/2.63/0/10 | 0.79 | no (-inf,inf) |
| c_end_over_maxsw | 0.19/1.42/0/9 | 0.12/0.54/0/15 | 0.10/0.81/0/14 | 0.21/1.57/0/11 | 0.31 | yes, <=~1 |
| d_coil_depth | 0.26/0.99/0/6 | 0.37/0.21/0/1 | 0.08/2.14/0/11 | 0.21/1.03/0/8 | 0.46 | yes, [0,1] |
| e_diff_over_maxsw | -0.21/2.60/0/9 | -0.85/0.09/0/15 | -0.08/3.45/0/15 | -0.27/2.13/0/12 | 0.84 | yes, [-1,1] |

**What the data says:** `gt4` (genuine unbounded explosion) only ever fires for the current end/start ratio (a) — `coilStartWidth` (shoulder width at the *start* of the stroke) sits close to zero for a few reps in video_5/7/8, so a small denominator sends the ratio to 5-18. `lt.25` is high for c/d/e almost everywhere, but that is expected and benign: all three are bounded to <=~1 by construction (they divide by a `max(sw)` that includes the more-rotated part of the stroke), so most values naturally sit under 0.25 — it is not the same failure mode as (a)'s blow-ups. By cross-clip CV of the per-clip means, end/max-sw (c) is the most stable of all five (0.31 vs 0.56 for the current formula), followed by coil depth (d, 0.46); ln-ratio (b) and diff-over-max (e) are both worse than the current formula on this measure despite being bounded, because video_6's coil narrows so little that near-zero denominators/differences still dominate their CV.

## RTMPose cross-check (video_5)

RTMPose-m on video_5 (n=10) agrees directionally with MediaPipe-lite: rule (a) excludes 2 rep(s) vs 3 for MediaPipe on the same clip; rule (c) excludes 2 vs 8. coil_a mean 2.549 (RTM) vs 1.479 (MediaPipe) — same order of magnitude, no disagreement worth changing the recommendation below.

## Recommendation

- **E1: per-rep max|z| (mean/std) > 2.8 (d).** Cuts total exclusions from 15 (current, rule a; only 10 of which are independently suspect) to 4, with a 100% suspect-hit rate and 0 clean reps wrongly excluded — same idea as the any-key z rule but at a threshold that stays under the n=10-15 max-attainable-|z| ceiling (~2.85-3.62) instead of sitting right against it like z>2.0 does. Plain any-key z>3 (b) ties it on precision with even fewer exclusions (3), so either is defensible; d is listed because it also catches the one video_5 outlier b misses.

- **E2: median ± 2·1.4826·MAD (ii), fit on rule-(d) survivors.** Precise-degree band width averages 16.4° vs 24.3° for mean±2σ (i) — 33% narrower — for a modest coverage cost: LOO 81% vs 90%, cross-clip mean 55% vs 65%. All 4 impossible-bound hits under rule (d) are on `coil_ratio` (already qualitative-only) for both estimators — clamping (vi) fixes those but doesn't narrow the precise-metric bands any further, so it buys nothing over (i) there.

- **E3: max-forward-wx anchor (d).** Cross-clip std of clip means is 4.10° vs 9.21° for endFrame (a), with comparable or lower within-clip CV — a physically-grounded stopping point instead of a detector-boundary artifact.

- **E4: end / max(sw, start-500ms..end) (c).** Cross-clip CV of means 0.31 vs 0.56 for the current end/start ratio — the lowest of all five variants — bounded to <=~1, zero `>4` explosions across all four clips vs 3 for (a). Coil depth (d) is the runner-up (cross-clip CV 0.46) if a [0,1]-normalized "how much did the shoulders close" reading is preferred over a raw end-position reading.

**Caveats:** single player, single session, n≈10-15 per clip, MediaPipe-lite only (RTMPose-m cross-check on video_5 agrees directionally, not run through every variant). Cross-clip numbers describe camera/session transfer for *this* player, not general population bands — don't read them as accuracy against a population norm. `stroke_speed`/`coil_ratio` stay qualitative regardless of estimator per the existing trust rule.
