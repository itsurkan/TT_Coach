# Forehand-drive feedback validation: handoff (2026-12-30)

## Status

- Branch `claude/affectionate-babbage-3fdbko`, draft [PR #5](https://github.com/itsurkan/TT_Coach/pull/5), CI green on `a02c5409`.
- Decided and in PR #5: General took over the leg measurement and the lesson drill was removed, see [Decision](#decision-general-takes-over-the-leg-measurement).
- No phone run yet.
- Background: [v7 derivation](../shipped-baseline-derivation.md#v7-general-drill-whole-stroke-legs-2026-12-30), [L-64](../DESIGN_LIMITATIONS.md).

## Question and method

- Question: are the forehand-drive cues right?
- Method: pose JSON -> full live path -> compare cues with a by-eye judgement of the footage.
- Deliberate faults in the phone recordings: 6 deep reps and 17 near-upright reps; the owner confirmed 9 of them as deliberate.

## Findings

Measured before the change. "General now" and "today" mean the old General (v6). The lesson drill mentioned below no longer exists.

### Knee cue

The old General drill read the BACK knee at wind-up, which looks straight even in a deep stance. The alternative was the front (non-hitting-side) knee, median over the whole stroke, band 122–142°. The band came from the lesson clip and `video_3`/`video_4`, not from the phone recordings.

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
- General flags all 9 lesson strokes: technique differs between good players. That is why the lesson became its own drill, since removed.

### Projection before the change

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

- With the old General's 0.8, walking towards the camera at the end of a clip is counted as a stroke (own clip: 9 found, 8 real; the same happens on `video_4`).
- With 0.4, no real stroke was lost on 8 recordings and 2 false ones disappeared.
- Not solved by 0.4: on `video_4` (10 real strokes by eye, the last one ends at 14.0 s) a false stroke at 15742 ms remains, with implausible angles (knee 176°, `elbow_work` −14°). Another one at 3910 ms falls before the start gate opens, so it is not coached.
- General now uses 0.4.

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

## Camera angle

Question: is feedback correct when the phone is not exactly side-on, and can the norms be shifted to the camera angle?

Method: MediaPipe world (3D) landmarks of two side-on clips (own clip, lesson clip) rotated to virtual cameras from 75° behind the player to 75° in front, replayed through the production code. Faults (straight legs, deep legs, lean +20/−18°, locked arm, short arm) were built into the 3D skeleton.

Limits: monocular 3D, two people, occlusion not simulated.

One real check (November smoke `run2`, camera really turned about 45° to the front), change versus side-on:

| Metric | Real | Virtual 45° |
|---|---|---|
| Knee | +33° | +25..+29° |
| Lean | −15° | −14..−16° |
| Shoulder | −30° | −22..−31° |
| Elbow at wind-up | +5° | +6..+20° |
| Elbow at finish | −8° | +1..+7° |

1. Within 10° of side-on everything holds.
2. Good strokes change as below (own / lesson clip). A bent knee looks straight from the front; the finish elbow looks over-closed from behind.

| Camera | Front knee | Lean | Shoulder | Follow-through |
|---|---|---|---|---|
| 20° front | +8/+11° | −2/−6° | −5/−7° | |
| 30° front | +17/+18° | −8/−9° | −16/−12° | |
| 45° front | +29/+25° | −16/−14° | −31/−22° | |
| 20° behind | | | | −12/−11° |
| 30° behind | | | | −25/−22° |
| 45° behind | | | | −61/−39° |

3. Separation (fault minus good) falls with angle, while per-stroke noise is 2–8°. At 45° the knee cannot be judged even with shifted norms.

| Fault | Side-on | 30° front | 45° front | 60° front |
|---|---|---|---|---|
| Straight legs | +45/+28° | +31/+13° | +21/+7° | |
| Deep legs | −23/−35° | −16/−26° | −8/−13° | |
| Locked arm (lesson clip) | −28° | | −14° | −11° |

4. **Bug: the app does not notice a camera behind the player.** `CameraAngleEstimator` uses |yaw| (p20), and from behind the shoulders pass through zero during each stroke. At virtual 30–60° behind, 45 of 48 good strokes were criticised (mostly "shorter follow-through"). In real lessons, 6 of 6 shots of one lesson filmed three-quarter from behind were accepted as side-on (app: 6–13°). In front it works: from about 20–30° the app withholds feedback. This describes the code before the [view-aware drill spec](../superpowers/specs/2026-12-30-view-aware-drill-design.md).
5. A signed estimate fixes detection: chest-to-camera positive (left minus right shoulder x, over 0.9 torso, asin), p20 on the hitting side (p80 if the other side faces the camera).
   - The same 6 lesson shots read −32..−40°; four side-on shots read +3..+5°.
   - Virtual: error up to about 12° up to 30°; underestimates at 45° (about 31–36°).
   - A 3 s window with strokes is within 2° of the full-clip value.
6. Shifting norms by an angle table learned on one person and tested on the other (pairs are the two test directions):

| Good strokes wrongly criticised, 30° front | Unshifted | Shifted |
|---|---|---|
| Knee | 90%/100% | 10%/0% |
| Lean | 30%/12% | 0%/12% |
| Shoulder | 70%/38% | 40%/12% |

   - Deep legs named: 0%/25% -> 70%/75%.
   - Shifting hurts the elbow cues at the front (own clip 20–30% -> 70–90% wrongly criticised), so do not shift them there.
   - From behind only the follow-through needs the shift (20°: 60%/50% -> 20%/0%).

Proposed rule (by estimated angle, not implemented). **Superseded by the [view-aware drill spec](../superpowers/specs/2026-12-30-view-aware-drill-design.md):** shifting the drill's angles did not work on coaches filmed from two sides, so the app uses the player's own norm there.

| Off side-on | Behaviour |
|---|---|
| Up to 10° | As now |
| 10–25° | Shift knee, lean, shoulder (front) or follow-through (behind) |
| Beyond 25°, either way | Only the cues marked yes in [the camera-side table](#what-each-camera-side-can-show); if none, ask to move the phone |

7. A separate knee problem exists at a perfect side view: the General drill reads the back knee at wind-up, which turns towards the camera. The lesson drill already used the front knee. Back vs front knee on the same strokes, four side-view lessons plus the lesson clip: 175/115, 160/130, 166/131, 170/129, 161/109° (the last is a topspin lesson).

### What each camera side can show

Data: 94 lesson scenes with at least 3 forehand strokes (599 strokes): side 24 scenes, three-quarter front 21, front 41, behind 8 (too few). Mostly topspin and drive mixed.

- In this analysis the view was named from head direction (nose versus ears, median over the scene); of 60 scenes checked by eye on stick figures, about 57 agree. The app itself goes by the shoulders first, see the [view-aware drill spec](../superpowers/specs/2026-12-30-view-aware-drill-design.md).
- Noise is the real stroke-to-stroke spread in that view. Fault size comes from the two 3D clips with built-in faults seen by a virtual camera.
- "yes" = the fault moves the number by at least 3 times the noise on both clips, "weak" = 2–3 times, "no" = less.

**Note:** these "yes" marks show only that the fault is visible on two virtual clips. The later check on the same coach filmed from two sides showed that the drill's norms do not carry over from the side to 45° or the front, even shifted, and that hip height does not follow the knee. What the app does now is in the [view-aware drill spec](../superpowers/specs/2026-12-30-view-aware-drill-design.md).

| Fault and measurement | Side | 45° front | Front (60–75°) | 30–45° behind (not used, too few scenes) |
|---|---|---|---|---|
| Legs too straight / too deep: knee angle | yes | no | no | yes |
| Legs too straight / too deep: hip height over feet / torso length | not usable, see the spec | not usable, see the spec | not usable, see the spec | not usable, see the spec |
| Torso lean | yes | yes | not reliable (needs a standing reference) | yes |
| Elbow too bent at wind-up | yes | yes | no | no |
| Locked elbow (`elbow_work`) | yes | no (1.9) | no | no |
| Hand finishes too low (hand height over shoulders) | yes | yes | yes | yes |
| Hand not lowered before the stroke | yes | yes | yes | yes |
| Stance too narrow | weak | yes | yes | no |
| Missing torso turn | yes (see below) | no | no | no |

Correction: "no" for the side view was wrong. `shoulder_turn` (backswing to finish, [L-66](../DESIGN_LIMITATIONS.md)) reads 3-4 degrees with the turn removed against 45-54 with it, in simulation. The three drills of that time had a minimum (topspin 33, lower arm 17, higher arm 35; [derivation](../shipped-baseline-derivation.md#shoulder-turn-bands-2026-12-30)); since 2027-01-02 there are five drills with minimums 59, 38, 51, 32, 52 ([80% rule](../shipped-baseline-derivation.md#narrow-built-in-drills-the-80-rule-2027-01-02)). Not yet checked on real strokes without a turn.

Real check, same coach filmed from several sides (4 coaches, 51 strokes from the front or three-quarter front, norm = that coach's own side view):

- Today's angle norms criticise 51 of 51.
- Hand finish height (tolerance 0.15 torso lengths) criticises 3 of 51.
- Example `GLDK9kKicGc`, side vs front: shoulder angle 62° vs 16–42°, finish elbow 107° vs 50–69°, hand finish height −0.09 vs −0.10..−0.03 torso lengths.

Limits:

- Hand finish height differs between coaches (−0.18 to +0.39), so its norm must be personal or wide.
- The app does not separate forehand from backhand. At the time of this check it refused to start unless the camera looked side-on; for what it does now see the [view-aware drill spec](../superpowers/specs/2026-12-30-view-aware-drill-design.md).

This was built as one drill that finds the camera side and switches the set of cues; side stays the default advice because only it shows the legs, the finish elbow and the drill's own norm (see the [view-aware drill spec](../superpowers/specs/2026-12-30-view-aware-drill-design.md)).

## YouTube lesson poses

Poses of 41 of the 58 videos are in draft [PR #6](https://github.com/itsurkan/TT_Coach/pull/6) (branch `claude/practical-tesla-xaipzt`, `data/youtube_poses_2026-12-30/`).

- 669 shots of 4 s or longer; 249 with legs visible (33 videos). Only a few contain continuous side-view forehand drives usable for the app. Views were named by looking at the frames.
- General drill as shipped: 0 clean strokes of 68 across four coaches' own drives (`lLsepKnpWOE` 35, `EmYKJLEgSxE` 9, `GLDK9kKicGc` 15, lesson clip 9).
- Lesson drill on the other three coaches: 0 clean of 56.
- The totals differ because General allows more hip travel: it counts 15 strokes in `GLDK9kKicGc`, the lesson drill 12 (35 + 9 + 12 = 56).

Norms built from the other coaches (without the topspin lesson), tested on the coach left out. Denominators are smaller because this run had the camera gate on, so strokes before it opens are not counted.

| Coach left out | Clean strokes | Note |
|---|---|---|
| `EmYKJLEgSxE` | 8/8 | |
| `GLDK9kKicGc` | 8/11 | |
| `lLsepKnpWOE` | 0/26 | knee 109–119°, deeper than the rest |
| Rosario | 0/6 | elbow and finish smaller |

- Correct technique differs between coaches by 20–30°, so narrow shared bands produce false cues. Use either wide bands that catch only gross faults, or a personal baseline.
- `lLsepKnpWOE` is a "4 main mistakes" lesson, but its mistake clips are filmed three-quarter from behind, so the app cannot be checked on them.
- `_D0FurWO_l0` at 3:11 and 3:33 is topspin, not drive: do not use it for drive norms.

## Decision: General takes over the leg measurement

Decided 2026-12-30, in PR #5.

- General uses `whole_stroke`: front-leg knee and torso lean over the whole stroke, hip tolerance 0.4, no speed band. Bands v7: knee 122–143, lean 16–40, arm bands unchanged. (Correction 2027-01-02: every built-in drill now has limits by the [80% rule](../shipped-baseline-derivation.md#narrow-built-in-drills-the-80-rule-2027-01-02).)
- The lesson drill is removed and its clip is in no shipped norm: one person, 9 strokes, about half slow motion, different arm technique. On 7 own recordings it had 0 of 96 strokes without a cue, and 93 of 94 side-view strokes of other coaches were criticised.
- A side stroke with none of the drill's metrics measured is not judged. After two side strokes in a row without a knee value the app asks to move the phone back.

7 own side-view recordings, 96–98 strokes, 9 deliberate leg faults, final code:

| | General before (v6) | General now (v7) |
|---|---|---|
| Deliberate leg faults named | 4 of 9 | 9 of 9 |
| Strokes without a cue | 17 of 98 | 47 of 96 |
| Lean cue on the 52 other strokes of the four phone recordings | 52 | 14 |
| Knee cue on 35–37 good strokes of three clips | 2 of 37 | 0 of 35 |

The lean band and partly the knee band were chosen on these same recordings, so expect worse on new ones. No phone run.

## Open idea: drills by stroke type

**Correction (2027-01-02):** there are now five narrow drills (three topspin, two drive), each with limits by the [80% rule](../shipped-baseline-derivation.md#narrow-built-in-drills-the-80-rule-2027-01-02); the text below describes an earlier state.

The owner wants 2–3 more precise drills with narrower ranges. Three are built now: forehand topspin (the General row) and two forehand drives, lower arm and higher arm (`custom_seed_forehand_drive_low`, `_high`, [derivation](../shipped-baseline-derivation.md#forehand-drive-drill-2026-12-30)).

Method: side view; norm = mean ± 2 SD of the other recordings in the group, 3° dead zone, tested on the recording left out.

- The owner's own recordings are forehand topspin, not drive (`video_3` and `video_4` were called drive clips before). The gap at the finish (elbow 71–91° there, 104–110° medians on the coaches' drives) is the difference between the two strokes.
- So own recordings are not part of the drive norm. Against it they give 3 of 93 clean: a different stroke, not a fault.
- Drive norm with all six angles, tested on the coach left out: `GLDK9kKicGc` 9/10, `EmYKJLEgSxE` 7/9, `lLsepKnpWOE` 2/24 (shoulder at the finish 89° against 62–65° for the others); 18 of 43 clean, so it failed.
- Without the shoulder, every coach weighing the same: 32 of 43 clean. This pooled norm mixed two techniques, so it is now only the fallback for an unknown drill.
- The coaches differ by the shoulder angle at the finish (two lessons 54–74°, one 82–103°), so each group has its own drill and norm: 18/18 and 22/23 clean on their own lessons, 0 on the other group's.
- The topspin norm came only from the owner's recordings `video_3`, `video_4` and one uploaded clip (until 2027-01-01); the 41 lessons were never part of that norm. Only three of the 41 have enough side-view drives; the rest show other camera sides, too few strokes, topspin or mixed strokes.
- To widen a group, add new side-view lessons only to the group whose shoulder angle they match.
- The topspin norm was one player's (until 2027-01-01). Topspin lessons show a more open elbow at the finish (`_D0FurWO_l0` about 108, `W1GEi84GG_Q` about 112), so it is not a general topspin norm.
- The pooled norm of all coaches is wide (shoulder 38–113, knee 99–145). The two groups are narrow only because they are two people and one person; one player's own baseline is still the better reference. There is one personal baseline (`forehand_drive_rtm`) for both strokes, so it must not be calibrated on one and used for the other.
- The owner's recordings also split by lean: 33–42 (`video_3`, `video_4`, own clip) vs 14–30 (smokeB_s1, run2). One group's norm applied to the other gives 0 clean. Unknown whether this is technique or camera position, so build no drill on it before new recordings.

Next: record 4–5 club players side-on, drive and topspin separately, with arm mistakes, and do a phone run. Ask the lesson authors before release.

## Video sources

Searched 2026-12-30 on YouTube in 15 languages (Russian, Ukrainian, Spanish, Chinese, Portuguese, German, French, Japanese, Korean, Polish, Vietnamese, Swedish, Italian, Turkish, Czech) and on archive.org in about 25.

- Poses were later extracted for 41 of the 58 (see [YouTube lesson poses](#youtube-lesson-poses)). The "Why" column below comes from titles and descriptions.
- YouTube's terms forbid downloading without permission, so a file or permission from the author is needed. No copies of the 58 found videos exist on archive.org.

| Lang | Link | Why |
|---|---|---|
| ja | https://www.youtube.com/watch?v=_D0FurWO_l0 | Coach Yokoyama, forehand drive form from several angles; 3:11 and 3:33 are topspin; not for drive norms |
| ru | https://www.youtube.com/watch?v=lLsepKnpWOE | 4 amateur mistakes in the forehand drive (Utochkin): mistake clips are three-quarter from behind, so this cannot be checked |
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
  -Pttc.replay.json=<pose.json>                              # General drill; -Pttc.replay.drill=general_v6 = old General
```

Other properties (`ttc.replay.gate`, `.hand`, `.bands`) are described in the harness KDoc. It does not model the focus filter or a busy voice channel.

Before trusting a run, check:

- the placement state;
- strokes found vs counted by eye;
- reported faults vs the by-eye judgement.

New drill: bands = mean ± 2 SD of at least 8 clean strokes, no speed/coil bands. Do not judge it on the strokes the bands came from.

## Next steps, in order

1. Record from the side, 45° in front and straight in front: 8 normal strokes first, then 5 each of low finish, hand not lowered, nearly straight legs. Expected: from the front the first two are named, legs only from the side.
2. Phone test of General with focus "Legs": 10 normal, 3 too deep, 3 with nearly straight legs, then legs out of the picture; write down what it said in each part. Also walk through the start from each side, including behind.
3. If normal strokes get praise or silence and faults get the right cue, the change is confirmed; otherwise fix the bands.
4. Record from the side 10 normal strokes and 10 without body turn: the turn cue should stay silent on the first and speak on the second.
5. Film 4–5 club players side-on, about 1 minute each. Worth more than lessons, because they show real mistakes from different people.
6. Get the authors' permission before relying on the candidate lessons.
7. Then decide on drills by stroke type (see [Open idea](#open-idea-drills-by-stroke-type)).

## Known leftovers

- A foot hidden behind the table that MediaPipe guesses inside the picture (score above 0.3) is not noticed.
- Editing a published drill drops `sharedCommunityId` (older bug).
- The wrist-speed metric is unchanged; the coil ratio was replaced by the shoulder turn (L-66).
- Test failures seen only in the cloud container (3 Robolectric downloads, 1 from running as root) all pass in CI.
- The viewer's voice presets and recorded clips lack the two new phrases (hand finishes too low, hand not lowered); the app reads them with TTS.
- The six new "keep the elbow open" phrases (finish elbow too folded) have no recorded clips; the app reads them with TTS. The old "finish higher" clips are unused but kept.
