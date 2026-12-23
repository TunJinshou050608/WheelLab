# Feedback on 0.4.0 — 23 December 2026

The input evidence was three user recordings, not a synthetic gesture as the starting point. The source videos remain private. The CSV is an approximate anonymized path digitized from the drawn touch marker, not Android MotionEvent telemetry.

## Observations and acceptance criteria

* Opening the picker should make its lower surface interactive. The fingerprint anchor remains the only opening gesture on the closed screen; once open, a new lower-area contact must use its own local origin. An unrelated upper-area touch must not interrupt a scroll.
* In the confirmation clip the user completes a loop, makes a short downward movement, then reverses vertically upward. In the original recording the intentional extended upward segment advances the preview insufficiently (~0.61), and does not launch. The baseline replay with scale 1.40, 1.46 and 1.55 confirms no launch. Acceptance: intentional upward departure launches; the preceding circle does not. Do not infer an exact desired app from the rendered path.
* In the direct-list clip the finger moves diagonally toward the left/down, while the intended motion is tangential scrolling. The old angular projection let the downward component cancel some horizontal displacement. Apply the horizontal projection to the curved rail while preserving vertical command arbitration. A slow movement must track at unit gain, and a short vigorous flick must gain without lag.
* Direct-list recording, approximate displayed position: 77.15 at 0.45 s, 78.54 at 0.50 s, 83.57 at 1.05 s. In the Xiaomi Clock timer recording the first strong flick goes from about 27 at 0.71 s to about 47–48 at 2.15 s. Early displayed speeds were similar (~28–32 slots/s) while continued travel was substantially longer on the clock. Different icon/number pitches and unknown raw touch events preclude an exact device-physics comparison. Calibrate direct-rail flight to visible slot speed, not pixel row size or presumed Xiaomi constants. Preserve the existing thumb-rotation profile.
* Direct-list lift should include the terminal horizontal displacement if present; a terminal UP must never itself act as confirmation. The fling should be monotonic, transfer the incoming velocity without a discontinuity, settle precisely at an integer slot and handle the actual list boundaries.

Reference implementation design reading (not a claim of Xiaomi's internals):
- AOSP OverScroller: https://android.googlesource.com/platform/frameworks/base/%2B/refs/heads/main/core/java/android/widget/OverScroller.java
- AOSP NumberPicker: https://android.googlesource.com/platform/frameworks/base/%2B/android14-d1-s3-release/core/java/android/widget/NumberPicker.java
- Android VelocityTracker: https://developer.android.com/reference/kotlin/android/view/VelocityTracker.html

The actual tactile result must still be evaluated on the user's phone. A compiled unit/adapter test is not a measurement of device frame timing or subjective hand feel.

## Controlled comparisons (same input, same 300-slot list)

CoastMeasure.java, 256 ms gesture, identical sample times and start position:

| Zone | 0.4.0 travel while held | candidate travel while held | 0.4.0 travel after release | candidate travel after release | ready old/new |
|---|---:|---:|---:|---:|---:|
| Thumb horizontal | 6.11 | 6.11 | 5.89 | 5.89 | 1030/1030 ms |
| Thumb circle | 12.36 | 12.36 | 11.64 | 11.64 | 1050/1050 ms |
| Direct rail | 3.55 | 5.23 | 3.45 | 13.77 | 880/1950 ms |

A higher-speed direct flick of 2 physical slots in 140 ms transports 4.689 slots before lift; a slow 720 ms stroke transports exactly 2.000. For a controlled release at 30 slots/s the direct coast target is approximately 21 slots, versus about 6.5 with the former profile.

UpwardReplay: 3/3 coordinate-scale hypotheses launch once at video time 2.100 s; baseline 0/3. This tests a digitized trajectory and cannot certify the original selected app. The new branch requires a genuinely opposite straight prefix followed by a straight reversal and departure beyond the earlier envelope, rather than treating every known-loop tangent as a departure.

Previous replay and holdouts:
- 360/360 positive confirmations, 405/405 negative gestures without launch.
- 637/637 irregular/elliptic after-pause confirmations, no loop false launch or wrong direction (one weak-motion case already present in 0.4.0).
- 240/240 variable two-loop after-pause confirmations; zero unrequested launch.
- QuickConfirmGrid: 75/75 confirmations, 49 exact and 75 within one detent relative to pre-turn reference, zero disagreement with preview, mean 61.7dp; unchanged from 0.4.0.
- Four replays from the previous user video with different horizontal handoff timestamps: zero wrong-direction movements and zero unrequested launch.

Pure Kotlin unit suite: 85/85 passed, including five feedback-focused tests.

Full Android/Robolectric suite: 97/97 passed, zero failed/skipped (including real WheelView MotionEvent delivery and visual QA). Native fresh lower-left and lower-right contacts, closed-state gating, direction reversal and upward confirmation tested. No APK was assembled in this feedback round.
