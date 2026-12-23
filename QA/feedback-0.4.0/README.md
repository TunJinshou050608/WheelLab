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
