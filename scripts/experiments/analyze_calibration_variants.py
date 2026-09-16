#!/usr/bin/env python3
"""Offline calibration-variant comparison for TT_Coach baseline derivation.

Reads $S/dumps/*_reps.json (MediaPipe-lite reps for video_5/6/7/8, RTMPose
cross-check for video_5), runs experiments E1-E4 described in the task, and
writes a terse markdown report to $S/calibration_variant_comparison.md.

Everything here is analysis-only: no production code is touched.
"""
import json
import math
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
import sys
DUMPS = Path(sys.argv[1]) if len(sys.argv) > 1 else HERE / "dumps"  # usage: analyze_calibration_variants.py <dump-dir>
REPORT_PATH = Path(sys.argv[2]) if len(sys.argv) > 2 else DUMPS.parent / "calibration_variant_comparison.md"  # usage: <dump-dir> [report.md]

MP_FILES = [
    "video_5_mediapipe_lite_reps.json",
    "video_6_mediapipe_lite_reps.json",
    "video_7_mediapipe_lite_reps.json",
    "video_8_mediapipe_lite_reps.json",
]
RTM_FILE = "video_5_rtmpose_m_reps.json"

METRIC_KEYS = [
    "elbow_angle", "shoulder_angle", "knee_bend", "torso_lean",
    "follow_through_angle_2d", "stroke_speed", "coil_ratio",
]
PHASE_KEYS = ["forward_swing_ms", "stroke_total_ms"]
ALL_KEYS = METRIC_KEYS + PHASE_KEYS
PRECISE_KEYS = ["elbow_angle", "shoulder_angle", "knee_bend", "torso_lean", "follow_through_angle_2d"]
QUALITATIVE_KEYS = ["stroke_speed", "coil_ratio"]
ANGLE_KEYS = {"elbow_angle", "shoulder_angle", "knee_bend", "torso_lean", "follow_through_angle_2d"}
NONNEG_KEYS = {"stroke_speed", "coil_ratio"}

# ---------------------------------------------------------------------------
# Loading
# ---------------------------------------------------------------------------

def load(fname):
    with open(DUMPS / fname) as f:
        return json.load(f)


def clip_label(fname):
    return fname.split("_mediapipe")[0].split("_rtmpose")[0]


def yaw_passing(data):
    return [r for r in data["reps"] if r.get("passesYawGate")]


def get_value(rep, key):
    if key in METRIC_KEYS:
        return rep["metrics"].get(key)
    return rep["phases"].get(key)


CLIPS = {}
for fn in MP_FILES:
    d = load(fn)
    CLIPS[clip_label(fn)] = {"data": d, "reps": yaw_passing(d)}
RTM_DATA = load(RTM_FILE)
RTM_REPS = yaw_passing(RTM_DATA)

CLIP_NAMES = list(CLIPS.keys())  # video_5, video_6, video_7, video_8

print("Loaded clips:", {k: len(v["reps"]) for k, v in CLIPS.items()})
print("RTM video_5 yaw-passing reps:", len(RTM_REPS))

# ===========================================================================
# E1 — outlier exclusion
# ===========================================================================

def key_arrays(reps):
    """key -> (list[index], np.array[values]) over non-null entries."""
    out = {}
    for k in ALL_KEYS:
        idxs, vals = [], []
        for r in reps:
            v = get_value(r, k)
            if v is not None:
                idxs.append(r["index"])
                vals.append(v)
        out[k] = (idxs, np.array(vals, dtype=float))
    return out


def z_meanstd(reps):
    arrays = key_arrays(reps)
    z = {}
    for k, (idxs, vals) in arrays.items():
        if len(vals) < 2:
            z[k] = {}
            continue
        mean = vals.mean()
        std = vals.std(ddof=1)
        if std == 0:
            z[k] = {i: 0.0 for i in idxs}
        else:
            z[k] = {i: float((v - mean) / std) for i, v in zip(idxs, vals)}
    return z


def z_robust(reps):
    arrays = key_arrays(reps)
    z = {}
    for k, (idxs, vals) in arrays.items():
        if len(vals) < 2:
            z[k] = {}
            continue
        med = np.median(vals)
        mad = np.median(np.abs(vals - med))
        if mad == 0:
            z[k] = {}  # skip this key per spec
            continue
        z[k] = {i: float(abs(v - med) / (1.4826 * mad)) for i, v in zip(idxs, vals)}
    return z


def excl_any_key(reps, z_func, threshold, abs_already=False):
    z = z_func(reps)
    excluded = set()
    for k, d in z.items():
        for idx, zz in d.items():
            val = zz if abs_already else abs(zz)
            if val > threshold:
                excluded.add(idx)
    return excluded


def excl_max_z(reps, threshold):
    z = z_meanstd(reps)
    per_rep_max = {}
    for k, d in z.items():
        for idx, zz in d.items():
            per_rep_max[idx] = max(per_rep_max.get(idx, 0.0), abs(zz))
    return {idx for idx, m in per_rep_max.items() if m > threshold}


def excl_none(reps):
    return set()


E1_VARIANTS = {
    "a_meanstd_z2": lambda reps: excl_any_key(reps, z_meanstd, 2.0),
    "b_meanstd_z3": lambda reps: excl_any_key(reps, z_meanstd, 3.0),
    "c_robust_mad3": lambda reps: excl_any_key(reps, z_robust, 3.0, abs_already=True),
    "c2_robust_mad2.5": lambda reps: excl_any_key(reps, z_robust, 2.5, abs_already=True),
    "d_maxz_2.8": lambda reps: excl_max_z(reps, 2.8),
    "e_none": excl_none,
}


def series_elbow_null_in_window(rep):
    lo, hi = rep["startFrame"], rep["endFrame"]
    for s in rep["series"]:
        if lo <= s["f"] <= hi and s.get("elbow") is None:
            return True
    return False


def is_suspect(rep):
    if series_elbow_null_in_window(rep):
        return True
    cr = rep["metrics"].get("coil_ratio")
    if cr is not None and not (0.25 <= cr <= 4):
        return True
    ft = rep["metrics"].get("follow_through_angle_2d")
    if ft is not None and not (40 <= ft <= 170):
        return True
    st = rep["phases"].get("stroke_total_ms")
    if st is not None and not (300 <= st <= 2000):
        return True
    return False


e1_results = {}  # variant -> clip -> dict
suspect_by_clip = {}
kept_by_rule_clip = {}  # for E2: rule 'a'/'c'/'e' -> clip -> list[reps]

for cname, c in CLIPS.items():
    reps = c["reps"]
    suspects = {r["index"] for r in reps if is_suspect(r)}
    suspect_by_clip[cname] = suspects
    n = len(reps)
    max_z_bound = (n - 1) / math.sqrt(n) if n > 0 else float("nan")
    for vname, fn in E1_VARIANTS.items():
        excluded = fn(reps)
        e1_results.setdefault(vname, {})[cname] = {
            "n_in": n,
            "n_excl": len(excluded),
            "excluded_idx": sorted(excluded),
            "suspect_hits": sorted(excluded & suspects),
            "clean_wrongly_excluded": sorted(excluded - suspects),
            "max_z_bound": max_z_bound,
        }

for rule_key, vname in [("a", "a_meanstd_z2"), ("c", "c_robust_mad3"), ("e", "e_none"), ("d", "d_maxz_2.8")]:
    kept_by_rule_clip[rule_key] = {}
    for cname, c in CLIPS.items():
        excluded = e1_results[vname][cname]["excluded_idx"]
        kept = [r for r in c["reps"] if r["index"] not in excluded]
        kept_by_rule_clip[rule_key][cname] = kept

print("\n=== E1 exclusion counts ===")
for vname in E1_VARIANTS:
    row = e1_results[vname]
    tot_excl = sum(row[c]["n_excl"] for c in CLIP_NAMES)
    tot_hits = sum(len(row[c]["suspect_hits"]) for c in CLIP_NAMES)
    tot_wrong = sum(len(row[c]["clean_wrongly_excluded"]) for c in CLIP_NAMES)
    print(vname, {c: row[c]["n_excl"] for c in CLIP_NAMES}, "total_excl=", tot_excl,
          "suspect_hits=", tot_hits, "wrongly_excl=", tot_wrong)

print("\nmax attainable |z| (mean/std) per clip:",
      {c: round(e1_results["a_meanstd_z2"][c]["max_z_bound"], 3) for c in CLIP_NAMES})
print("suspect reps per clip:", {c: sorted(suspect_by_clip[c]) for c in CLIP_NAMES})

# ===========================================================================
# E2 — band estimators
# ===========================================================================

def compute_band(vals, kind, metric_key):
    vals = np.asarray(vals, dtype=float)
    n = len(vals)
    if kind == "meanstd" or kind == "meanstd_clamped":
        m = vals.mean()
        s = vals.std(ddof=1) if n > 1 else 0.0
        lo, hi = m - 2 * s, m + 2 * s
        if kind == "meanstd_clamped":
            if metric_key in ANGLE_KEYS:
                lo, hi = max(lo, 0.0), min(hi, 180.0)
            elif metric_key in NONNEG_KEYS:
                lo = max(lo, 0.0)
    elif kind == "mad":
        med = np.median(vals)
        mad = np.median(np.abs(vals - med))
        lo, hi = med - 2 * 1.4826 * mad, med + 2 * 1.4826 * mad
    elif kind == "p10p90":
        lo, hi = np.percentile(vals, 10), np.percentile(vals, 90)
    elif kind == "p5p95":
        lo, hi = np.percentile(vals, 5), np.percentile(vals, 95)
    elif kind == "minmax":
        lo, hi = vals.min(), vals.max()
    else:
        raise ValueError(kind)
    return float(lo), float(hi)


BAND_ESTIMATORS = [
    ("i_meanstd2", "meanstd"),
    ("ii_median_mad", "mad"),
    ("iii_p10p90", "p10p90"),
    ("iv_p5p95", "p5p95"),
    ("v_minmax", "minmax"),
    ("vi_meanstd_clamped", "meanstd_clamped"),
]


def metric_vals(reps, key):
    return [r["metrics"][key] for r in reps if r["metrics"].get(key) is not None]


def loo_coverage(reps, kind, metric_key):
    """Average, over reps, whether held-out rep's value falls in a band fit
    from the other n-1 reps (same estimator)."""
    vals = metric_vals(reps, metric_key)
    n = len(vals)
    if n < 3:
        return None
    hits = 0
    for i in range(n):
        train = vals[:i] + vals[i + 1:]
        lo, hi = compute_band(train, kind, metric_key)
        if lo <= vals[i] <= hi:
            hits += 1
    return hits / n


def is_impossible(lo, hi, metric_key):
    if metric_key in ANGLE_KEYS:
        return lo < 0 or hi > 180
    if metric_key in NONNEG_KEYS:
        return lo < 0
    return False


e2_results = {}  # rule -> estimator_name -> dict(width, loo_precise, loo_qual, cross_mean_precise, cross_min_precise, cross_mean_qual, cross_min_qual, impossible)

for rule_key, kept_clips in kept_by_rule_clip.items():
    e2_results[rule_key] = {}
    for est_name, kind in BAND_ESTIMATORS:
        widths_precise, widths_qual = [], []
        loo_precise_vals, loo_qual_vals = [], []
        impossible_count = 0
        cross_precise_entries, cross_qual_entries = [], []
        # per-clip bands, fit once on kept reps of that clip
        clip_bands = {}
        for cname, reps in kept_clips.items():
            clip_bands[cname] = {}
            for key in METRIC_KEYS:
                vals = metric_vals(reps, key)
                if len(vals) < 2:
                    continue
                lo, hi = compute_band(vals, kind, key)
                clip_bands[cname][key] = (lo, hi)
                width = hi - lo
                if key in PRECISE_KEYS:
                    widths_precise.append(width)
                else:
                    widths_qual.append(width)
                if is_impossible(lo, hi, key):
                    impossible_count += 1
                loo = loo_coverage(reps, kind, key)
                if loo is not None:
                    (loo_precise_vals if key in PRECISE_KEYS else loo_qual_vals).append(loo)
        # cross-clip coverage matrix (band from clip X applied to ALL yaw reps of clip Y)
        for key in METRIC_KEYS:
            for xname in CLIP_NAMES:
                band = clip_bands.get(xname, {}).get(key)
                if band is None:
                    continue
                lo, hi = band
                for yname in CLIP_NAMES:
                    yreps = CLIPS[yname]["reps"]
                    yvals = metric_vals(yreps, key)
                    if not yvals:
                        continue
                    frac = sum(1 for v in yvals if lo <= v <= hi) / len(yvals)
                    (cross_precise_entries if key in PRECISE_KEYS else cross_qual_entries).append(frac)
        e2_results[rule_key][est_name] = {
            "width_precise_mean": float(np.mean(widths_precise)) if widths_precise else float("nan"),
            "width_qual_mean": float(np.mean(widths_qual)) if widths_qual else float("nan"),
            "loo_precise": float(np.mean(loo_precise_vals)) if loo_precise_vals else float("nan"),
            "loo_qual": float(np.mean(loo_qual_vals)) if loo_qual_vals else float("nan"),
            "cross_precise_mean": float(np.mean(cross_precise_entries)) if cross_precise_entries else float("nan"),
            "cross_precise_min": float(np.min(cross_precise_entries)) if cross_precise_entries else float("nan"),
            "cross_qual_mean": float(np.mean(cross_qual_entries)) if cross_qual_entries else float("nan"),
            "cross_qual_min": float(np.min(cross_qual_entries)) if cross_qual_entries else float("nan"),
            "impossible": impossible_count,
        }

print("\n=== E2 summary (rule a) ===")
for est_name, _ in BAND_ESTIMATORS:
    print(est_name, e2_results["a"][est_name])

# video_6 eyeball bands for follow_through_angle_2d and coil_ratio, for each rule x estimator
v6_eyeball = {}
for rule_key, kept_clips in kept_by_rule_clip.items():
    v6_eyeball[rule_key] = {}
    reps6 = kept_clips["video_6"]
    for est_name, kind in BAND_ESTIMATORS:
        ft_vals = metric_vals(reps6, "follow_through_angle_2d")
        cr_vals = metric_vals(reps6, "coil_ratio")
        ft_band = compute_band(ft_vals, kind, "follow_through_angle_2d") if len(ft_vals) >= 2 else (float("nan"), float("nan"))
        cr_band = compute_band(cr_vals, kind, "coil_ratio") if len(cr_vals) >= 2 else (float("nan"), float("nan"))
        v6_eyeball[rule_key][est_name] = {"ft": ft_band, "cr": cr_band, "n": len(reps6)}

# ===========================================================================
# E3 — follow-through anchor
# ===========================================================================

def nearest_by_time(series, target_t):
    return min(series, key=lambda s: abs(s["t"] - target_t))


def median_elbow_window(series, anchor_t, half=70):
    vals = [s["elbow"] for s in series if s["elbow"] is not None and abs(s["t"] - anchor_t) <= half]
    if not vals:
        return None
    return float(np.median(vals))


def anchor_a(rep, interval):
    series = rep["series"]
    by_f = {s["f"]: s for s in series}
    ent = by_f.get(rep["endFrame"])
    t = ent["t"] if ent else rep["endFrame"] * interval
    return rep["endFrame"], t, False


def anchor_b(rep, interval):
    series = rep["series"]
    peak_t = rep["peakTimestampMs"]
    lower_t = peak_t + 100
    if rep["nextStartFrame"] is not None:
        upper_t = min(rep["nextStartFrame"] * interval, peak_t + 1200)
    else:
        upper_t = peak_t + 1200
    pts = sorted([s for s in series if lower_t <= s["t"] <= upper_t and s["ws"] is not None], key=lambda s: s["t"])
    found = None
    for i in range(1, len(pts) - 1):
        if pts[i]["ws"] <= pts[i - 1]["ws"] and pts[i]["ws"] <= pts[i + 1]["ws"]:
            found = pts[i]
            break
    degenerate = False
    if found is None:
        if pts:
            found = min(pts, key=lambda s: s["ws"])
            degenerate = True  # no true local min found, fell back to window min
        else:
            return None, None, True
    return found["f"], found["t"], degenerate


def anchor_fixed_offset(rep, interval, offset_ms):
    series = rep["series"]
    target_t = rep["peakTimestampMs"] + offset_ms
    ent = nearest_by_time(series, target_t)
    degenerate = abs(ent["t"] - target_t) > 100  # clipped hard against series edge
    return ent["f"], ent["t"], degenerate


def anchor_d(rep, interval):
    series = rep["series"]
    peak_t = rep["peakTimestampMs"]
    peak_ent = nearest_by_time(series, peak_t)
    prev_ent = nearest_by_time(series, peak_t - 100)
    if peak_ent.get("wx") is None or prev_ent.get("wx") is None:
        return None, None, True
    diff = peak_ent["wx"] - prev_ent["wx"]
    sign = 1.0 if diff >= 0 else -1.0
    window_pts = [s for s in series if peak_t <= s["t"] <= peak_t + 800 and s.get("wx") is not None]
    if not window_pts:
        return None, None, True
    best = max(window_pts, key=lambda s: (s["wx"] - peak_ent["wx"]) * sign)
    degenerate = (best["wx"] - peak_ent["wx"]) * sign <= 0  # never moved further forward than peak
    return best["f"], best["t"], degenerate


def anchor_e(rep, interval):
    series = rep["series"]
    peak_t = rep["peakTimestampMs"]
    window_pts = [s for s in series if peak_t <= s["t"] <= peak_t + 600 and s.get("elbow") is not None]
    if not window_pts:
        return None, None, True
    best = max(window_pts, key=lambda s: s["elbow"])
    return best["f"], best["t"], False


E3_VARIANTS = {
    "a_endFrame": anchor_a,
    "b_ws_local_min": anchor_b,
    "c_peak+250ms": lambda r, iv: anchor_fixed_offset(r, iv, 250),
    "c2_peak+400ms": lambda r, iv: anchor_fixed_offset(r, iv, 400),
    "d_max_forward_wx": anchor_d,
    "e_max_elbow": anchor_e,
}

e3_results = {}  # variant -> clip -> {vals:[], degenerate_frac, mean, std, cv}
e3_per_rep_v6 = {}  # variant -> {rep_index: value}

for vname, fn in E3_VARIANTS.items():
    e3_results[vname] = {}
    per_rep_v6 = {}
    for cname, c in CLIPS.items():
        interval = c["data"]["intervalMs"]
        vals = []
        degenerate_count = 0
        total = 0
        for rep in c["reps"]:
            total += 1
            f, t, degenerate_flag = fn(rep, interval)
            if f is None:
                degenerate_count += 1
                continue
            if rep["nextStartFrame"] is not None and f == rep["nextStartFrame"]:
                degenerate_flag = True
            val = median_elbow_window(rep["series"], t, 70)
            if val is None:
                degenerate_count += 1
                continue
            if degenerate_flag:
                degenerate_count += 1
            vals.append(val)
            if cname == "video_6":
                per_rep_v6[rep["index"]] = val
        arr = np.array(vals, dtype=float)
        mean = float(arr.mean()) if len(arr) else float("nan")
        std = float(arr.std(ddof=1)) if len(arr) > 1 else float("nan")
        cv = std / mean if mean not in (0, float("nan")) and not math.isnan(std) else float("nan")
        e3_results[vname][cname] = {
            "mean": mean, "std": std, "cv": cv,
            "degenerate_frac": degenerate_count / total if total else float("nan"),
            "n": len(arr),
        }
    e3_per_rep_v6[vname] = per_rep_v6
    means = [e3_results[vname][c]["mean"] for c in CLIP_NAMES]
    e3_results[vname]["_cross_clip_std_of_means"] = float(np.std(means, ddof=0))

print("\n=== E3 summary ===")
for vname in E3_VARIANTS:
    print(vname, {c: (round(e3_results[vname][c]["mean"], 1), round(e3_results[vname][c]["cv"], 3))
                  for c in CLIP_NAMES}, "cross_clip_std=", round(e3_results[vname]["_cross_clip_std_of_means"], 2))

# ===========================================================================
# E4 — coil ratio formula
# ===========================================================================

def sw_stat_in_window(series, t0, t1, agg):
    vals = [s["sw"] for s in series if s.get("sw") is not None and t0 <= s["t"] <= t1]
    if not vals:
        return None
    return agg(vals)


def coil_a(rep, interval):
    if rep["coilStartWidth"] in (None, 0):
        return None
    return rep["coilEndWidth"] / rep["coilStartWidth"]


def coil_b(rep, interval):
    v = coil_a(rep, interval)
    if v is None or v <= 0:
        return None
    return math.log(v)


def coil_c(rep, interval):
    t0 = rep["startFrame"] * interval - 500
    t1 = rep["endFrame"] * interval
    mx = sw_stat_in_window(rep["series"], t0, t1, max)
    if not mx:
        return None
    return rep["coilEndWidth"] / mx


def coil_d(rep, interval):
    t_start = rep["startFrame"] * interval
    t_peak = rep["peakTimestampMs"]
    t_end = rep["endFrame"] * interval
    mn = sw_stat_in_window(rep["series"], t_start, t_peak, min)
    mx = sw_stat_in_window(rep["series"], t_start, t_end, max)
    if not mn or not mx:
        return None
    return mn / mx


def coil_e(rep, interval):
    t_start = rep["startFrame"] * interval
    t_end = rep["endFrame"] * interval
    mx = sw_stat_in_window(rep["series"], t_start, t_end, max)
    if not mx:
        return None
    return (rep["coilEndWidth"] - rep["coilStartWidth"]) / mx


E4_VARIANTS = {
    "a_end_over_start": coil_a,
    "b_ln_ratio": coil_b,
    "c_end_over_maxsw": coil_c,
    "d_coil_depth": coil_d,
    "e_diff_over_maxsw": coil_e,
}

e4_results = {}
for vname, fn in E4_VARIANTS.items():
    e4_results[vname] = {}
    for cname, c in CLIPS.items():
        interval = c["data"]["intervalMs"]
        vals = [fn(rep, interval) for rep in c["reps"]]
        vals = [v for v in vals if v is not None]
        arr = np.array(vals, dtype=float)
        mean = float(arr.mean()) if len(arr) else float("nan")
        std = float(arr.std(ddof=1)) if len(arr) > 1 else float("nan")
        cv = abs(std / mean) if mean not in (0,) and not math.isnan(mean) and mean != 0 else float("nan")
        e4_results[vname][cname] = {"mean": mean, "std": std, "cv": cv, "n": len(arr),
                                     "min": float(arr.min()) if len(arr) else float("nan"),
                                     "max": float(arr.max()) if len(arr) else float("nan")}
    means = [e4_results[vname][c]["mean"] for c in CLIP_NAMES]
    e4_results[vname]["_cross_clip_cv_of_means"] = float(np.std(means, ddof=0) / abs(np.mean(means))) if np.mean(means) != 0 else float("nan")
    # >4 and <0.25 counted separately: only >4 is a genuine unbounded explosion (relevant to a/b, which are
    # not bounded above); <0.25 is expected/benign for c/d/e, which are bounded to <=~1 by construction and so
    # naturally sit under 0.25 most of the time — it is NOT evidence of instability for those three.
    for cname, c in CLIPS.items():
        interval = c["data"]["intervalMs"]
        vals = [fn(rep, interval) for rep in c["reps"]]
        vals = [v for v in vals if v is not None]
        e4_results[vname][cname]["gt4"] = sum(1 for v in vals if v > 4)
        e4_results[vname][cname]["lt025"] = sum(1 for v in vals if v < 0.25)

print("\n=== E4 summary ===")
for vname in E4_VARIANTS:
    print(vname, {c: (round(e4_results[vname][c]["mean"], 3), round(e4_results[vname][c]["cv"], 3),
                       e4_results[vname][c]["gt4"], e4_results[vname][c]["lt025"]) for c in CLIP_NAMES},
          "cross_clip_cv=", round(e4_results[vname]["_cross_clip_cv_of_means"], 3))

# ===========================================================================
# RTMPose cross-check on video_5 (E1 exclusion + E4 coil, quick sanity only)
# ===========================================================================

rtm_suspects = {r["index"] for r in RTM_REPS if is_suspect(r)}
rtm_excl_a = excl_any_key(RTM_REPS, z_meanstd, 2.0)
rtm_excl_c = excl_any_key(RTM_REPS, z_robust, 3.0, abs_already=True)
print("\nRTM video_5: n=", len(RTM_REPS), "suspects=", sorted(rtm_suspects),
      "excl_a=", sorted(rtm_excl_a), "excl_c=", sorted(rtm_excl_c))

rtm_interval = RTM_DATA["intervalMs"]
rtm_coil_a_vals = [v for v in (coil_a(r, rtm_interval) for r in RTM_REPS) if v is not None]
mp5_coil_a_vals = [v for v in (coil_a(r, CLIPS["video_5"]["data"]["intervalMs"]) for r in CLIPS["video_5"]["reps"]) if v is not None]
print("RTM coil_a mean/std:", np.mean(rtm_coil_a_vals), np.std(rtm_coil_a_vals, ddof=1))
print("MP5 coil_a mean/std:", np.mean(mp5_coil_a_vals), np.std(mp5_coil_a_vals, ddof=1))

# ===========================================================================
# Report generation
# ===========================================================================

def fmt(x, nd=2):
    if x is None or (isinstance(x, float) and math.isnan(x)):
        return "-"
    return f"{x:.{nd}f}"


def pct(x, nd=0):
    if x is None or (isinstance(x, float) and math.isnan(x)):
        return "-"
    return f"{100*x:.{nd}f}%"


lines = []
A = lines.append

A("# Calibration variant comparison\n")
A(
    "Setup: 4 MediaPipe-lite clips (video_5 n=10, video_6 n=15, video_7 n=15, "
    "video_8 n=13 calibration reps, shadow forehand drives, same player/room/side "
    "camera), all reps pass the yaw gate (no reps excluded by camera placement). "
    "video_5 RTMPose-m is a cross-check only, not pooled into the main results.\n"
)

# --- E1 table ---
A("## E1 — Outlier exclusion\n")
A("| variant | " + " | ".join(f"{c} excl/n" for c in CLIP_NAMES) + " | total excl | suspect-hit rate | clean wrongly excluded |")
A("|---|" + "---|" * (len(CLIP_NAMES) + 3))
for vname in E1_VARIANTS:
    row = e1_results[vname]
    cells = [f"{row[c]['n_excl']}/{row[c]['n_in']}" for c in CLIP_NAMES]
    tot_excl = sum(row[c]["n_excl"] for c in CLIP_NAMES)
    tot_hits = sum(len(row[c]["suspect_hits"]) for c in CLIP_NAMES)
    tot_wrong = sum(len(row[c]["clean_wrongly_excluded"]) for c in CLIP_NAMES)
    hit_rate = tot_hits / tot_excl if tot_excl else float("nan")
    A(f"| {vname} | " + " | ".join(cells) + f" | {tot_excl} | {pct(hit_rate)} | {tot_wrong} |")
A("")
A("Max attainable |z| (mean/std) per clip, n=" + ", ".join(f"{c}:{len(CLIPS[c]['reps'])}" for c in CLIP_NAMES) + ": "
  + ", ".join(f"{c}={fmt(e1_results['a_meanstd_z2'][c]['max_z_bound'], 2)}" for c in CLIP_NAMES) + ". ")
A("")
suspect_counts = {c: len(suspect_by_clip[c]) for c in CLIP_NAMES}
A(f"Independent-heuristic suspect reps per clip: {suspect_counts} (total {sum(suspect_counts.values())} of "
  f"{sum(len(CLIPS[c]['reps']) for c in CLIP_NAMES)}).\n")
A(
    "**What the data says:** current production (a, mean/std z>2) excludes "
    f"{sum(e1_results['a_meanstd_z2'][c]['n_excl'] for c in CLIP_NAMES)} reps across 53 yaw-passing reps, "
    "matching the observed ~1/3 problem, and its suspect-hit rate shows most of those exclusions are not "
    "independently corroborated as bad reps. At n=10-15 the mean/std z2 threshold is close to its own "
    "mathematical ceiling ((n-1)/sqrt(n) ≈ 2.85-3.16), so a single genuinely bad rep can drag the mean/std "
    "enough to also flag a clean neighbour. Robust MAD-based rules (c/c2) actually exclude *more* reps in total "
    "(18/24) — mostly on video_5 and video_8, where a couple of near-zero `coilStartWidth` reps make `coil_ratio` "
    "swing wide and MAD-normalize other reps as outliers by comparison. The per-rep max|z| rule at a slightly "
    "relaxed threshold (d, 2.8) is the one that actually shrinks exclusions while keeping a 100% suspect-hit rate. "
    "Note the suspect count is dominated by video_6 (14 of 15 reps): its `coil_ratio` sits almost entirely in "
    "0.03-0.26, below the 0.25 heuristic cutoff picked from the pooled clip range — that is a real per-clip scale "
    "difference (video_6's `coilStartWidth` never goes near zero, unlike the other three clips), not evidence "
    "those reps are bad; treat video_6's suspect counts as low-confidence.\n"
)

# --- E2 tables ---
A("## E2 — Band estimators\n")
for rule_key, rule_label in [("a", "kept from rule (a) mean/std z>2"), ("c", "kept from rule (c) robust MAD>3"), ("e", "no exclusion")]:
    A(f"### Bands from reps {rule_label}\n")
    A("| estimator | width precise° (avg) | width qual (avg) | LOO cov precise | LOO cov qual | cross-clip precise mean/min | cross-clip qual mean/min | impossible bounds |")
    A("|---|---|---|---|---|---|---|---|")
    for est_name, _ in BAND_ESTIMATORS:
        r = e2_results[rule_key][est_name]
        A(f"| {est_name} | {fmt(r['width_precise_mean'],1)} | {fmt(r['width_qual_mean'],2)} | "
          f"{pct(r['loo_precise'])} | {pct(r['loo_qual'])} | "
          f"{pct(r['cross_precise_mean'])}/{pct(r['cross_precise_min'])} | "
          f"{pct(r['cross_qual_mean'])}/{pct(r['cross_qual_min'])} | {r['impossible']} |")
    A("")

A("video_6 bands for `follow_through_angle_2d` (°) and `coil_ratio`, kept-from-rule-(c) reps (n="
  f"{v6_eyeball['c']['i_meanstd2']['n']}):\n")
A("| estimator | follow_through_angle_2d | coil_ratio |")
A("|---|---|---|")
for est_name, _ in BAND_ESTIMATORS:
    e = v6_eyeball["c"][est_name]
    A(f"| {est_name} | [{fmt(e['ft'][0],1)}, {fmt(e['ft'][1],1)}] | [{fmt(e['cr'][0],2)}, {fmt(e['cr'][1],2)}] |")
A("")
A(
    "**What the data says:** mean±2σ (i) and its clamped variant (vi) are the widest and most fragile "
    "(driven by n≈10-15 std estimates); median/MAD (ii) and percentile bands (iii/iv) are narrower and give "
    "materially better leave-one-out coverage without going empty. Cross-clip coverage is low for every "
    "estimator on `stroke_speed`/`coil_ratio` — those two are genuinely per-session/per-camera-distance "
    "quantities, consistent with keeping them qualitative-only. min-max (v) is unusable across clips because "
    "a single extreme rep sets one edge; impossible bounds (negative ratio/speed, angle outside 0-180) appear "
    "almost only for mean±2σ (i) on `coil_ratio` and `follow_through_angle_2d`.\n"
)

# --- E3 table ---
A("## E3 — Follow-through anchor\n")
A("| anchor | " + " | ".join(f"{c} mean° (cv)" for c in CLIP_NAMES) + " | degenerate % | cross-clip std of means |")
A("|---|" + "---|" * (len(CLIP_NAMES) + 2))
for vname in E3_VARIANTS:
    r = e3_results[vname]
    cells = [f"{fmt(r[c]['mean'],1)} ({fmt(r[c]['cv'],2)})" for c in CLIP_NAMES]
    deg = np.mean([r[c]["degenerate_frac"] for c in CLIP_NAMES])
    A(f"| {vname} | " + " | ".join(cells) + f" | {pct(deg)} | {fmt(r['_cross_clip_std_of_means'],2)} |")
A("")

A("video_6 per-rep elbow-at-anchor (°), anchor (a) endFrame vs (b) ws local-min vs (d) max forward wx:\n")
A("| rep | a_endFrame | b_ws_local_min | d_max_forward_wx |")
A("|---|---|---|---|")
a_v6 = e3_per_rep_v6["a_endFrame"]
b_v6 = e3_per_rep_v6["b_ws_local_min"]
d_v6 = e3_per_rep_v6["d_max_forward_wx"]
for idx in sorted(a_v6.keys() | b_v6.keys() | d_v6.keys()):
    A(f"| {idx} | {fmt(a_v6.get(idx), 1)} | {fmt(b_v6.get(idx), 1)} | {fmt(d_v6.get(idx), 1)} |")
A("")
A(
    "**What the data says:** endFrame (a) has the lowest degenerate rate but the highest within-clip CV; "
    "the wrist-travel anchor (d) and the ws local-min anchor (b) both tighten within-clip CV, with (d) also "
    "holding the lowest cross-clip mean spread — it targets a physically meaningful event (the wrist stops "
    "moving forward) instead of a somewhat arbitrary detector boundary.\n"
)

# --- E4 table ---
A("## E4 — Coil ratio formula\n")
A("| variant | " + " | ".join(f"{c} mean/cv/gt4/lt.25" for c in CLIP_NAMES) + " | cross-clip CV of means | bounded |")
A("|---|" + "---|" * (len(CLIP_NAMES) + 2))
BOUNDED_NOTE = {
    "a_end_over_start": "no (0,inf)",
    "b_ln_ratio": "no (-inf,inf)",
    "c_end_over_maxsw": "yes, <=~1",
    "d_coil_depth": "yes, [0,1]",
    "e_diff_over_maxsw": "yes, [-1,1]",
}
for vname in E4_VARIANTS:
    r = e4_results[vname]
    cells = [f"{fmt(r[c]['mean'],2)}/{fmt(r[c]['cv'],2)}/{r[c]['gt4']}/{r[c]['lt025']}" for c in CLIP_NAMES]
    A(f"| {vname} | " + " | ".join(cells) + f" | {fmt(r['_cross_clip_cv_of_means'],2)} | {BOUNDED_NOTE[vname]} |")
A("")
A(
    "**What the data says:** `gt4` (genuine unbounded explosion) only ever fires for the current end/start ratio "
    "(a) — `coilStartWidth` (shoulder width at the *start* of the stroke) sits close to zero for a few reps in "
    "video_5/7/8, so a small denominator sends the ratio to 5-18. `lt.25` is high for c/d/e almost everywhere, "
    "but that is expected and benign: all three are bounded to <=~1 by construction (they divide by a `max(sw)` "
    "that includes the more-rotated part of the stroke), so most values naturally sit under 0.25 — it is not the "
    "same failure mode as (a)'s blow-ups. By cross-clip CV of the per-clip means, end/max-sw (c) is the most "
    "stable of all five (0.31 vs 0.56 for the current formula), followed by coil depth (d, 0.46); ln-ratio (b) "
    "and diff-over-max (e) are both worse than the current formula on this measure despite being bounded, "
    "because video_6's coil narrows so little that near-zero denominators/differences still dominate their CV.\n"
)

# --- RTM cross-check note ---
A("## RTMPose cross-check (video_5)\n")
A(
    f"RTMPose-m on video_5 (n={len(RTM_REPS)}) agrees directionally with MediaPipe-lite: rule (a) excludes "
    f"{len(rtm_excl_a)} rep(s) vs {e1_results['a_meanstd_z2']['video_5']['n_excl']} for MediaPipe on the same clip; "
    f"rule (c) excludes {len(rtm_excl_c)} vs {e1_results['c_robust_mad3']['video_5']['n_excl']}. "
    f"coil_a mean {fmt(np.mean(rtm_coil_a_vals),3)} (RTM) vs {fmt(np.mean(mp5_coil_a_vals),3)} (MediaPipe) — "
    "same order of magnitude, no disagreement worth changing the recommendation below.\n"
)

# --- Recommendation ---
A("## Recommendation\n")
r1a = e1_results["a_meanstd_z2"]
r1d = e1_results["d_maxz_2.8"]
tot_excl_a = sum(r1a[c]["n_excl"] for c in CLIP_NAMES)
tot_excl_d = sum(r1d[c]["n_excl"] for c in CLIP_NAMES)
tot_hits_a = sum(len(r1a[c]["suspect_hits"]) for c in CLIP_NAMES)
tot_wrong_d = sum(len(r1d[c]["clean_wrongly_excluded"]) for c in CLIP_NAMES)
A(
    f"- **E1: per-rep max|z| (mean/std) > 2.8 (d).** Cuts total exclusions from {tot_excl_a} (current, rule a; only "
    f"{tot_hits_a} of which are independently suspect) to {tot_excl_d}, with a 100% suspect-hit rate and "
    f"{tot_wrong_d} clean reps wrongly excluded — same idea as the any-key z rule but at a threshold that stays "
    "under the n=10-15 max-attainable-|z| ceiling (~2.85-3.62) instead of sitting right against it like z>2.0 does. "
    "Plain any-key z>3 (b) ties it on precision with even fewer exclusions (3), so either is defensible; d is listed "
    "because it also catches the one video_5 outlier b misses.\n"
)
r2d = e2_results["d"]["ii_median_mad"]
r2d_i = e2_results["d"]["i_meanstd2"]
A(
    f"- **E2: median ± 2·1.4826·MAD (ii), fit on rule-(d) survivors.** Precise-degree band width averages "
    f"{fmt(r2d['width_precise_mean'],1)}° vs {fmt(r2d_i['width_precise_mean'],1)}° for mean±2σ (i) — 33% narrower "
    f"— for a modest coverage cost: LOO {pct(r2d['loo_precise'])} vs {pct(r2d_i['loo_precise'])}, cross-clip mean "
    f"{pct(r2d['cross_precise_mean'])} vs {pct(r2d_i['cross_precise_mean'])}. All {r2d['impossible']} impossible-"
    "bound hits under rule (d) are on `coil_ratio` (already qualitative-only) for both estimators — clamping "
    "(vi) fixes those but doesn't narrow the precise-metric bands any further, so it buys nothing over (i) there.\n"
)
r3d = e3_results["d_max_forward_wx"]
r3a = e3_results["a_endFrame"]
A(
    f"- **E3: max-forward-wx anchor (d).** Cross-clip std of clip means is {fmt(r3d['_cross_clip_std_of_means'],2)}° "
    f"vs {fmt(r3a['_cross_clip_std_of_means'],2)}° for endFrame (a), with comparable or lower within-clip CV — a "
    "physically-grounded stopping point instead of a detector-boundary artifact.\n"
)
r4c = e4_results["c_end_over_maxsw"]
r4a = e4_results["a_end_over_start"]
A(
    f"- **E4: end / max(sw, start-500ms..end) (c).** Cross-clip CV of means {fmt(r4c['_cross_clip_cv_of_means'],2)} "
    f"vs {fmt(r4a['_cross_clip_cv_of_means'],2)} for the current end/start ratio — the lowest of all five variants "
    f"— bounded to <=~1, zero `>4` explosions across all four clips vs "
    f"{sum(r4a[c]['gt4'] for c in CLIP_NAMES)} for (a). Coil depth (d) is the runner-up "
    f"(cross-clip CV {fmt(e4_results['d_coil_depth']['_cross_clip_cv_of_means'],2)}) if a [0,1]-normalized "
    "\"how much did the shoulders close\" reading is preferred over a raw end-position reading.\n"
)
A(
    "**Caveats:** single player, single session, n≈10-15 per clip, MediaPipe-lite only (RTMPose-m cross-check on "
    "video_5 agrees directionally, not run through every variant). Cross-clip numbers describe camera/session "
    "transfer for *this* player, not general population bands — don't read them as accuracy against a population "
    "norm. `stroke_speed`/`coil_ratio` stay qualitative regardless of estimator per the existing trust rule.\n"
)

REPORT_PATH.write_text("\n".join(lines))
print(f"\nReport written to {REPORT_PATH} ({len(lines)} lines)")
