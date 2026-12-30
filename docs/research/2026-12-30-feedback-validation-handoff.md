# Forehand-drive feedback validation: handoff (2026-12-30)

## Status

- Branch `claude/affectionate-babbage-3fdbko`, draft [PR #5](https://github.com/itsurkan/TT_Coach/pull/5), CI green on `a02c5409`.
- No phone run yet.
- Background: [lesson-drill derivation](../shipped-baseline-derivation.md#lesson-drill-forehand_rosario_bands-2026-12-30), [L-64](../DESIGN_LIMITATIONS.md).

## Question and method

- Question: are the forehand-drive cues right?
- Method: pose JSON -> full live path -> compare cues with a by-eye judgement of the footage.
- Deliberate faults in the phone recordings: 6 deep reps and 17 near-upright reps; the owner confirmed 9 of them as deliberate.

## Findings

### Knee cue

The General drill reads the BACK knee at wind-up, which looks straight even in a deep stance. The alternative is the front (non-hitting-side) knee, median over the whole stroke, band 122–142°. The band came from the lesson clip and `video_3`/`video_4`, not from the phone recordings.

| On 66 phone reps | General now | Front knee, whole stroke |
|---|---|---|
| Deep reps named | 0/6 | 5/6 |
| Near-upright reps named | 7/17 | 17/17 |
| False knee cues on normal reps | 16/43 | 6/43 |
| 9 confirmed deliberate faults | 3/9 | 9/9 |

### Arm and torso cues

| Injected arm/torso faults | Named |
|---|---|
| Today's bands | 10/12 |
| Wide bands that make the lesson clip fully clean (`elbow_windup` >= 115, `elbow_work` >= 25, shoulder 50–98, follow-through 65–101) | 6/12 |

- Do not widen the arm bands; collect more people first.
- General flags all 9 lesson strokes: technique differs between good players. That is why the lesson became its own drill.

### What moving General would do

Front knee 122–142 plus whole-stroke lean 16–40. 7 recordings, 101 reps, real settings (hip 0.8, gate on).

| Measure | Now | After |
|---|---|---|
| Deliberate leg faults named | 3/9 | 9/9 |
| Spoken knee cues | 0/35 | 10/32 |
| Spoken "lean more" | 26/35 | 1/32 |
| Clean reps | 17 | 27 |
| Spoken "slower" | 2 | 10 |

Caveats:

- The lean band was chosen on the same recordings, so its result is optimistic.
- The speed band (3.97–5.65, two clips) becomes the most frequent cue and should be dropped in the same change.
- General would become a `whole_stroke` drill, so community sharing is hidden for it.
- A user's own edited knee band must be reset (different leg).

### Hip tolerance

- With General's 0.8, walking towards the camera at the end of a clip is counted as a stroke (own clip: 9 found, 8 real; the same happens on `video_4`).
- With 0.4, no real stroke was lost on 8 recordings and 2 false ones disappeared.
- Not solved by 0.4: on `video_4` (10 real strokes by eye, the last one ends at 14.0 s) a false stroke at 15742 ms remains, with implausible angles (knee 176°, `elbow_work` −14°). Another one at 3910 ms falls before the start gate opens, so it is not coached.

### Own side-on clip

`20260611_174759.mp4`, not committed: 15.7 s, 720x1280, 30 fps, camera 11° off side-on, 10 real strokes, gate opens at 4.1 s.

- General: 8 real strokes counted, 3 clean, 4x `elbow_windup` too low (144–146°), 1x `torso_lean` too low. The walking stroke above is counted on top of these and gets its own cues.
- Lesson drill: this technique mostly gets "shoulder too low"; with only the knee band active it gets praise.

| Metric | Lesson | This clip |
|---|---|---|
| Front knee | 124–140 | 122–127 |
| Lean | 15–25 | 36–41 |
| Shoulder at finish | 88–96 | 61–82 |
| Elbow at finish | 92–100 | 73–80 |

### Repeatability

The same clip exported at 33 ms and at 17 ms (which duplicates every frame) finds the same strokes (9 peaks within 70 ms), but per-stroke angles move:

- elbow at wind-up up to 6°, knee up to about 3°, shoulder up to 9° in one stroke; usually 0–3°;
- `elbow_windup` cues drop from 4 to 1, because the values (144–149° vs 146–151°) sit at the 150° limit.

So a stroke within a few degrees of a band edge is not reliably a fault. A 3° dead zone already exists (`CueDeadbands`); whether a wider one helps is worth testing (not done).

### Trained model vs rules

Keep the rules. [Published work](https://arxiv.org/html/2606.15992) reports 50.56% accuracy for stroke quality on unseen players; there is no labelled data of correct vs faulty amateur strokes; language models do not solve pose or technique judgement.

## Decision pending (owner's)

Move General to the new knee/lean measurement? Recommendation: yes, but only after the phone check of the lesson drill, as a separate PR, dropping the speed band at the same time.

## Video sources

Searched 2026-12-30 on YouTube in 15 languages (Russian, Ukrainian, Spanish, Chinese, Portuguese, German, French, Japanese, Korean, Polish, Vietnamese, Swedish, Italian, Turkish, Czech) and on archive.org in about 25.

- **None of the candidates was analysed:** only titles and descriptions were seen; camera angle unconfirmed.
- YouTube's terms forbid downloading without permission, so a file or permission from the author is needed. No copies of the 58 found videos exist on archive.org.

| Lang | Link | Why |
|---|---|---|
| ja | https://www.youtube.com/watch?v=_D0FurWO_l0 | Coach Yokoyama, forehand drive form from several angles; first candidate for a new lesson drill |
| ru | https://www.youtube.com/watch?v=lLsepKnpWOE | 4 amateur mistakes in the forehand drive (Utochkin): does the app name the coach's mistake? |
| pt | https://www.youtube.com/watch?v=jlHdkXc-xg8 | Movement-correction practice, forehand and backhand (Nakatani): before/after |
| zh | https://www.youtube.com/watch?v=ZjaDBk9CKbU | Five tips on leg push and knee bend |
| zh | https://www.youtube.com/watch?v=QHh2eVhFukc | Ma Long, side view, slow motion; topspin, not drive |
| zh | https://www.youtube.com/watch?v=W1GEi84GG_Q | Lin Gaoyuan, side view, slow motion; topspin, not drive |
| de | https://www.youtube.com/watch?v=EmYKJLEgSxE | Forehand counter technique (Besinger) |
| ko | https://www.youtube.com/watch?v=J4mwDbXBaTg | Forehand long, Hwang Se-jun club |
| es | https://www.youtube.com/watch?v=-6K88dc-SME | Basic forehand (Díaz Tarazona) |

- Analysed and reachable: https://archive.org/details/table-tennis-lessons-ping-pong (English lessons, licence not stated). "Forehand Counterhit", side view from 101.8 s for 16.4 s, is the lesson clip.
- Labelled but not tried: [OpenTTGames + extended labels](https://arxiv.org/html/2512.19327v2): 12 match videos, fixed side camera, 120 fps, stroke type, body lean and foot labels. Non-commercial licence, so not for shipping bands.

## Analysing a new clip

Clip requirements: side-on, whole body including feet, at least 5 (better 10–15) uncut strokes in a row, no slow motion if the speed metric matters.

`--interval` is the clip's real frame step, `round(1000 / fps)`: 17 for 60 fps, 20 for 50, 33 for 30, 40 for 25. A smaller interval exports pictures twice (the own clip: 924 frames instead of 476) and changes the result.

```sh
ffprobe -v error -select_streams v:0 -show_entries stream=avg_frame_rate -of csv=p=0 <video>
.venv/bin/python scripts/poses/export_poses_mediapipe.py <video> --model lite --interval <step>
./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.LiveFeedbackReplayHarness" \
  -Pttc.replay.json=<pose.json>                              # General drill
./gradlew :shared:jvmTest --tests "com.ttcoachai.shared.drill.LiveFeedbackReplayHarness" \
  -Pttc.replay.json=<pose.json> -Pttc.replay.drill=rosario   # lesson drill
```

Other properties (`ttc.replay.gate`, `.hand`, `.bands`) are described in the harness KDoc. It does not model the focus filter or a busy voice channel.

Before trusting a run, check:

- the placement state;
- strokes found vs counted by eye;
- reported faults vs the by-eye judgement.

New lesson drill: bands = mean ± 2 sd of at least 8 clean strokes, no speed/coil bands, one drill per coach, follow the pattern of commit `a02c5409`.

## Next steps, in order

1. Phone test of the lesson drill with focus "Legs": 10 normal, 3 too deep, 3 with nearly straight legs; write down what it said in each part.
2. If normal reps get praise or silence and faults get the right cue, make the General change as its own PR; otherwise fix the lesson drill only.
3. Film 4–5 club players side-on, about 1 minute each. Worth more than lessons, because they show real mistakes from different people.
4. Get files or permission for the candidate lessons and run them.
5. Before release: permission for the coach's name, or a neutral drill name.

## Known leftovers

- The explanation picture highlights the back knee although the lesson drill measures the front one.
- Editing a published drill drops `sharedCommunityId` (older bug).
- The wrist-speed and coil metrics are unchanged.
- Test failures seen only in the cloud container (3 Robolectric downloads, 1 from running as root) all pass in CI.
