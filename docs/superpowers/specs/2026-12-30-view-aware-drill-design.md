# View-aware forehand drill

Date: 2026-12-30
Status: built and replayed on the lesson poses; not yet run on a phone. Background: the "Camera angle" section of
[docs/research/2026-12-30-feedback-validation-handoff.md](../../research/2026-12-30-feedback-validation-handoff.md).

## Goal

One drill, not one per camera side. The app finds where the phone stands, confirms it with the
player's strokes and gives only the cues that are reliable from there.

## What the data says

Source: 94 lesson scenes with at least 3 forehand strokes (poses only); own side-view recordings;
two 3D clips with built-in faults, seen by a virtual camera.

1. **Finding the side.** The side comes from the signed shoulder width over the stroke: 0 = side,
   + = in front, - = behind. On own side recordings the shoulders read 0..6 deg while the head
   (nose versus ears) read -5..25, so with the head alone a phone 20..30 deg in front was still
   judged with the drill's norm and good strokes were criticised. The head only helps to tell 45 deg
   from front. The unsigned shoulder check is not enough either: it calls 15 of 21
   three-quarter-front scenes, and a coach filmed at 36 deg, "side".
2. **Shifting the drill's angles by the camera angle does not work.** The shift learnt on two 3D
   clips was tested on coaches filmed from two sides (45 strokes at 25..50 deg, 68 in front).
   Good strokes criticised at 25..50 deg, without shift -> with shift:

   | Cue | Without shift | With shift |
   |---|---|---|
   | Elbow at wind-up | 37 of 45 | 41 of 45 |
   | Shoulder | 35 of 45 | 28 of 45 |
   | Lean | 16 of 45 | 18 of 45 |

   Example: the elbow at wind-up was predicted 6..13 deg wider and was 17..63 deg narrower.
3. **The player's own norm from the same phone position works.** Norm = median of the first
   6 strokes, checked on the rest of the scene:
   - strokes with any cue: 1 of 40 at 25..50 deg, 0 of 49 in front;
   - the built-in faults are still caught: low finish, hand not lowered, lean (both clips);
     elbow closed at wind-up (both clips at 30 deg, one of two at 45 deg);
     measured per stroke, offline: the finish-height and start-height faults were also caught at 60
     and 75 deg on both clips, and lean at 30 and 45 deg on both clips;
   - lessons that mix several stroke types: 1 of 25.

   Tolerances were chosen on these same scenes, so expect worse numbers on new ones.

   The -22 deg offset in the head angle is empirical, and the 10 deg side limit is provisional.
4. **Not used.**
   - Hip height for the legs. Relative to torso length it did not follow the real knee angle in
     side recordings with deliberate knee faults (correlation 0.08). Relative to the picture it
     shows a deep squat (0.76..0.91 of normal) but not straight legs (0.99..1.07, while normal
     strokes are 0.95..1.04), and straight legs are the common fault.
   - Knee, shoulder, finish elbow and `elbow_work`: unreliable outside the side view.
   - Behind: too few scenes (8), and 10 of 19 good strokes were criticised even by hand height,
     so there is no feedback from there.

## Design

| Camera side | Angle, deg | Norm | Cues |
|---|---|---|---|
| Side | -10..10 | the drill's norm, as before | all current cues |
| 45 deg front | 10..50 | own first 6 strokes | hand finishes too low, hand not lowered before the stroke, lean, elbow closed at wind-up |
| Front | 50 and more | own first 6 strokes | hand finishes too low, hand not lowered before the stroke |
| Behind | below -10 | none | none; the app asks to move the phone |

The pieces:

- **`CameraViewEstimator`**, over the frames of a stroke or a 3 s window:
  - `chest = (leftShoulder.x - rightShoulder.x) / shoulderToTorso / torso`, angle = `asin(chest)`
  - the 20th percentile of the frames; the 80th if the nose shows the camera is on the player's
    non-hitting side
  - only when that says more than 10 deg, the head angle is read too and the larger one is taken:
    `90 - atan2(|forward|, lateral) - 22`, with `forward = (nose.x - midEars.x) / 0.115 / torso`
    and `lateral = (leftEar.x - rightEar.x) / 0.155 / torso` (medians)
- **`CameraViewMonitor`**: the side is provisional at first and follows the 3 s window at once,
  because the player may still be walking into position. Two strokes in a row that fit it confirm
  it. A confirmed side is re-checked all the time and changes only on a stroke, when the window has
  pointed elsewhere for at least 4 s and this stroke and the previous one both fit the new side.
  Turning to the phone or picking up balls changes nothing. A confirmed side the drill has no cues
  for (always the case behind) has nothing to protect: it follows the window at once.
- **`ViewPlacementTracker`**: the monitor and the start gate. The session does not start by itself
  from any side the drill has no cues for.
- **Per-stroke check**: the stroke's own angle must fit the side (slack 5 deg at the -10 and 10 deg
  bounds, 10 deg at 50), else the stroke is not judged. On a slow pose model fewer frames are
  enough for that angle; from the side, a stroke without one falls back to the yaw check.
- **`HandHeightMetrics`**: `finish_height` and `start_height` in torso lengths. They are not in
  `ALL_KEYS`, so personal baselines do not change.
- **`ViewCuePolicy`** tolerances: finish height and start height 0.20 and 0.25 torso lengths,
  lean 12 deg, elbow 24 deg.
- **`SamePlaceNorm`**: 6 strokes. A metric whose first strokes spread wider than its tolerance
  stays silent. The norm is dropped when the camera angle drifts by more than 15 deg. The norm is
  learnt again when the same cue comes 8 strokes in a row: then the first six were probably not
  the player's normal stroke. A stroke with nothing measurable is not judged and never praised.
- **Calibration** of a personal baseline refuses a camera that is not at the side.

What the player hears: nothing about the camera side until a stroke is hit. With the first stroke
from a front view the app says it is learning the stroke, and with the first stroke compared with
the norm that it is ready. A stroke that cannot be cued gets its own line: one for a camera behind,
one for a view this drill has no cues for. Before the start the screen shows the found side.

## Replay through the shipped code

Made while a separate lesson drill still existed. It has since been removed, and General measures the
legs and lean over the whole stroke with new bands (L-64).

Shared tests: 843, 0 failed.

### Lesson scenes

94 scenes, lesson-drill bands; "before" = the code before the view-aware drill.

| Scenes | Judged / criticised before | Judged / criticised now |
|---|---|---|
| behind, 6 | 32 / 32 | does not start by itself, no cues |
| 45 deg front, 15 | 24 / 24 | own norm 41 / 1; plus 6 / 6 still read as side |
| front, 27 | 8 / 8 (5 started) | 95 / 12 |
| side, 23 | 109 / 108 | drill's norm 94 / 93 (other coaches against one coach's bands, as before); own norm 16 / 0 |
| mixed-stroke lessons at 45 deg, 13 | 28 / 28 | own norm 31 / 6; 11 / 11 read as side |
| mixed-stroke lessons from the side, 8 | 51 / 51 | 31 / 31 |

- 8 of the 12 in front are in one scene that did not start with the stroke.
- Learning strokes in the front and 45 deg scenes: 303, never judged, so short sessions from the
  front give little.

### Own side recordings

212 strokes judged before (both drills): 202 same verdict, 2 different, 2 silent, 6 before the
start.

### Walking in and pausing (stitched recordings)

| Test | Side | Front | 45 deg |
|---|---|---|---|
| 6 s facing the phone before the strokes: right side among the first 8 strokes | 55 of 56 | 127 of 135 | 22 of 40 |
| 12 s facing the phone mid-session: right side in the first 5 strokes after it | 33 of 34 | 65 of 66 | 11 of 21 |

The other 45 deg strokes read as front, which only means fewer cues; in the walk-in test none was
wrongly criticised.

### Virtual camera near the side

Good strokes only, criticised / judged. Two 3D clips, each with its own 0 deg bands.

- -5..+10 deg: 0 on both clips. 15 deg: 1/7 and 0/2. 20..30 deg: 0 on both (few strokes judged,
  the first six are learnt).
- The drill's norm without the camera-side check gave 4/9 and 6/10 at 20 deg, 8/9 and 9/10 at
  25 deg.
- Behind, 20 deg and more: no cues. 15 deg behind: no cues on one clip, 4/8 criticised on the
  other. 10 deg behind: 2/4 and 0/7. A phone a little behind the player is the weak spot.

### Built-in faults after 8 good strokes

Virtual camera in front; named / strokes, lesson clip; second clip.

| Fault | 20 deg | 30 deg | 45 deg | 60 deg | 75 deg |
|---|---|---|---|---|---|
| Low finish | 8/8; 8/9 | 8/8; 8/9 | 8/8; 7/7 | 7/7; 0/5 (norm not learnt) | 6/6; 7/7 |
| Hand not lowered | 7/8; 8/8 | 8/8; 8/8 | 8/8; 7/7 | 7/7; 5/5 | 6/6; 7/7 |
| Leaning less | 8/8; 7/7 | 8/8; 8/8 | 2/8; 0/9 | | |
| Elbow closed at wind-up | 8/8; 7/7 | 7/8; 6/7 | 3/7; 0/5 | | |

Straight legs: never named from 20 deg on. Good strokes in the same runs: 1 criticised, at 75 deg
(and 1 of 7 later good strokes there).

## What this does not do

- Own norm means "keep doing your stroke", not "do the lesson's stroke". If the first six strokes
  are wrong, the app will not say so. The side view stays the advice, because only there does the
  drill's own norm apply.
- No legs from 45 deg or the front; no body rotation from there either. The side view does have
  one (`shoulder_turn`, L-66); "from any side" was wrong.
- Forehand and backhand are not told apart. A high or strongly tilted camera is not checked.
- A camera on the player's non-hitting side is handled in the angle, but checked by unit tests only
  (3 lesson scenes at most), not on footage.
- Tolerances were chosen on the same lesson scenes; the walk-in and pause tests are stitched
  recordings.
- Not yet run on a phone. Not yet tested with real deliberate mistakes filmed from the front.

## Plan

- [x] 1. Shared core with tests
- [x] 2. App wiring and texts (UA and EN)
- [x] 3. Replay of all lesson scenes through the shipped code
- [ ] 4. Phone check, and a recording with deliberate mistakes from 45 deg and the front
      (needs the player)
