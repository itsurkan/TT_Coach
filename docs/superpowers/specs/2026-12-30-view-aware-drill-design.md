# View-aware forehand drill

Date: 2026-12-30
Status: built and replayed on the lesson poses; not yet run on a phone. Background: the "Camera angle" section of
[docs/research/2026-12-30-feedback-validation-handoff.md](../../research/2026-12-30-feedback-validation-handoff.md).

## Goal

One drill, not one per camera side. The app finds where the phone stands in the first seconds and
gives only the cues that are reliable from there.

## What the data says

Source: 94 lesson scenes with at least 3 forehand strokes (poses only); own side-view recordings;
two 3D clips with built-in faults, seen by a virtual camera.

1. **Finding the side.** The angle comes from the head (nose versus ears): 0 = side, + = in front,
   - = behind. Checked per stroke on the player's own side recordings (7 clips, 111 strokes):
   98 were named side, 13 were named otherwise because the head was turned. Those 13 are left
   without cues and are never judged with the wrong norm. The present shoulder check calls 15 of
   21 three-quarter-front scenes, and a coach filmed at 36 deg, "side".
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

   The -22 deg offset in the angle is empirical, and the 25 deg side limit is provisional (the knee
   already shifts at 20..30 deg).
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
| Side | -22..25 | the drill's norm, as before | all current cues |
| 45 deg front | 25..50 | own first 6 strokes | hand finishes too low, hand not lowered before the stroke, lean, elbow closed at wind-up |
| Front | 50 and more | own first 6 strokes | hand finishes too low, hand not lowered before the stroke |
| Behind | below -22 | none | none; the app asks to move the phone |

The pieces:

- **`CameraViewEstimator`**, per frame:
  - `forward = (nose.x - midEars.x) / 0.115 / torso`
  - `lateral = (leftEar.x - rightEar.x) / 0.155 / torso`
  - `angle = 90 - atan2(|median forward|, median lateral) - 22` (atan2 in degrees)
- **`CameraViewMonitor`**: 3 s window. Before the start the view follows at once; during the
  session a new view must hold for 4 s.
- **`ViewPlacementTracker`**: the view, the old shoulder check and the start gate. If the head says
  side but the shoulders do not, the view is "unclear" and there are no cues.
- **Per-stroke check**: the stroke's own angle must agree with the view within 10 deg, else the
  stroke is not judged.
- **`HandHeightMetrics`**: `finish_height` and `start_height` in torso lengths. They are not in
  `ALL_KEYS`, so personal baselines do not change.
- **`ViewCuePolicy`** tolerances: finish height and start height 0.20 and 0.25 torso lengths,
  lean 12 deg, elbow 24 deg.
- **`SamePlaceNorm`**: 6 strokes. A metric whose first strokes spread wider than its tolerance
  stays silent. The norm is dropped when the camera angle drifts by more than 15 deg. The norm is
  learnt again when the same cue comes 8 strokes in a row: then the first six were probably not
  the player's normal stroke. A stroke with nothing measurable is not judged and never praised.
- **Calibration** of a personal baseline now refuses a camera that is not at the side.

What the player hears: from the front, the app asks for six normal strokes, then says it is ready.

## Replay through the shipped code

94 lesson scenes, lesson-drill bands; "today" = the code before this change.

| Scenes | Judged / criticised before | Judged / criticised now |
|---|---|---|
| behind, 6 | 32 / 32 | session does not start by itself; after "Start anyway" still no cues |
| 45 deg front, 15 | 24 / 24 | from the 45 deg norm 41 / 1; plus 4 / 4 where the coach's head looked "side" |
| front, 27 | 8 / 8 (started on 5 of 27) | 93 / 11 |
| side, 23 | 109 / 108 | 107 / 106 with the drill's norm (other coaches against one coach's bands, as before); 4 / 0 with the own norm |
| mixed-stroke lessons at 45 deg, 13 | 28 / 28 | 45 deg norm 34 / 6; "side" 7 / 7 |

- 8 of the 11 in front are one scene whose first six "strokes" were not the stroke; after 8 the
  norm is learnt again.
- The first six strokes per place are never judged (227 strokes of the front and 45 deg scenes),
  so short sessions from the front give little.
- Own side recordings (both drills, 212 strokes judged before): 189 the same verdict, 2 different,
  15 now silent (head turned to the phone, mostly right after the start), 6 before the start (the
  start moves: up to 3.4 s later on one recording, up to 5.8 s earlier on another).
- Built-in faults after 8 good strokes, virtual camera, shipped code:
  - low finish named in 7 of 7 to 8 of 8 strokes at 30 and 45 deg (both clips; one stroke missed
    at 30 deg on one clip);
  - hand not lowered in all strokes at 30, 45 and 60 deg (both clips);
  - at 60 and 75 deg one clip was too short or its view changed, so the norm for low finish was
    not learnt there;
  - lean and elbow at wind-up were caught only on one of the two clips at 30 deg in the live run,
    because the view changed between 45 deg and front during learning;
  - at 45 deg leaning less is caught in 2 of 8 strokes and a folded elbow not at all.
- A faster view switch (2 s hold instead of 4 s) was tried: 4 more side strokes kept, but twice as
  many wrong "side" judgements in the 45 deg scenes, so 4 s stays.

## What this does not do

- Own norm means "keep doing your stroke", not "do the lesson's stroke". If the first six strokes
  are wrong, the app will not say so. The side view stays the advice, because only there does the
  drill's own norm apply.
- No legs from 45 deg or the front; no body rotation from any side.
- Forehand and backhand are not told apart. A high or strongly tilted camera is not checked. A
  camera on the player's non-hitting side is not told apart from one on the hitting side.
- Not yet run on a phone. Not yet tested with real deliberate mistakes filmed from the front.

## Plan

- [x] 1. Shared core with tests
- [ ] 2. App wiring and texts (UA and EN)
- [x] 3. Replay of all lesson scenes through the shipped code
- [ ] 4. Phone check, and a recording with deliberate mistakes from 45 deg and the front
      (needs the player)
