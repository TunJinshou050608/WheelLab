# 0.5.0 real-device feedback: transport ownership and velocity mapping

Four recordings were inspected, including the debug text (mode, position, vertical intent progress). The videos show different forms of gesture input: prolonged thumb loops, repeated direct rail flicks, horizontal thumb scrubbing, and small eccentric loops. They are private and not committed here.

Observed examples (screen-recorded diagnostic values, not raw MotionEvent telemetry; times approximate at 20 fps):

- Large loop: 3.70 s ROTATION 50.59 → 3.75 s MICRO 50.65 → 3.80 s MICRO 50.13 → 3.85 s ROTATION 50.63. Another at 9.40 s ROTATION 68.88 → 9.45 s MICRO 67.58. Position reversals accompany temporary classification changes. At 6.40–6.45 s, VERTICAL preview progresses 0.26→0.42 during a loop and withdraws at 6.50 s. Several more transient vertical previews are visible.
- Direct repeated swipes: 1.85 s ARC_DRAG 65.99 → 1.90 s VERTICAL 66.31 (0.32 preview); another ARC_DRAG → VERTICAL at 6.05–6.10 and 10.30–10.35 s. The existing implementation suppresses transport and depletes release velocity whenever a candidate is held, even if the intended transport is still horizontal.
- Small loop: 2.00 s ROTATION 109.73 → 2.05 s MICRO 109.12. The recognizer has confused a locally horizontal portion of a continuous loop with a new gesture.
- A pure linear thumb drag originally has no velocity gearing at all; the rotational and direct rail paths apply different curves. In a controlled 80dp displacement at 1200ms, 600ms, 240ms, and 120ms, the released 0.5.0 responds with the same 4.167 slots before lift. This directly contradicts the requested touchpad-like behavior.

Design targets:
1. In continuous looping, estimate winding from distributed path evidence. A single position outlier or locally horizontal tangent cannot reverse it. A deliberate reversal and departure retains a way to change ownership.
2. For a horizontal rail swipe, tentative vertical evidence may not take away actual horizontal displacement. True deliberate vertical commands still freeze and launch the chosen app once.
3. Apply a common speed-dependent transfer principle to all transport zones: fixed base gain at low speed, progressive measured acceleration at higher speed, sample-time integration, immediate signed reversal, and bounded maximum output speed. Physical rail pitch differs from thumb pitch. Do not reinterpret capacitive pressure as physical force.
4. Use recent signed visible transport for release velocity, decay to exactly zero, and separate rapid glide from tiny precise stopping. Catch from current visible position, no endpoint jump.

References for velocity and adaptive transport (not copied code or a claim of a particular device implementation):
- https://wayland.freedesktop.org/libinput/doc/latest/pointer-acceleration.html
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/libs/input/VelocityTracker.cpp
- https://developer.android.com/develop/ui/views/touch-and-input/gestures/movement

`loop-fast.csv` and `loop-small.csv` contain short relative trajectories approximated by detecting the moving gray touch marker in the first part of two videos at 60 fps. The marker is not raw touch telemetry; dense overlapping traces and compression cause position ambiguity. Test three plausible px/dp scales. Do not use these digitized trajectories as exact device latency or force measurements. `MotionTransferReplay.java` also gives repeatable controlled speed/zone comparisons from an interior list position. The Android regression suite and trajectory comparisons are recorded below.

## Controlled transport comparisons

Same physical trace, interior position; numbers are displayed detents traversed while the finger is in contact, not total distance after lift.

| Input | Duration | 0.5.0 | Candidate |
|---|---:|---:|---:|
| Horizontal thumb, 80dp | 1200 ms | 4.17 | 4.17 |
| Horizontal thumb, 80dp | 600 ms | 4.17 | 4.34 |
| Horizontal thumb, 80dp | 240 ms | 4.17 | 8.54 |
| Horizontal thumb, 80dp | 120 ms | 4.17 | 12.04 |
| Elliptic thumb loop | 1200 ms | 7.33 | 7.69 |
| Elliptic thumb loop | 600 ms | 7.46 | 12.37 |
| Elliptic thumb loop | 240 ms | 9.09 | 22.11 |
| Elliptic thumb loop | 120 ms | 10.05 | 23.09 |
| Direct rail, 2 physical slots | 1200 ms | 2.00 | 2.00 |
| Direct rail, 2 physical slots | 600 ms | 2.00 | 2.04 |
| Direct rail, 2 physical slots | 240 ms | 3.57 | 4.65 |
| Direct rail, 2 physical slots | 120 ms | 4.71 | 6.22 |

The gain is integrated over wall time, with a common adaptive profile scaled for the physical pitch of each zone. Extreme velocity gently compresses at the upper end rather than reversing or carrying infinite gain. The acceleration control now affects every zone, and the common free-flight projection applies to all modes. A default-strength 30-slot/s lift projects about 30 slots; stronger lifts are gradually compressed instead of hitting a fixed arbitrary travel cap. Real list endpoints still absorb momentum. Slow detent placement and waiting before lift do not produce unwanted extra travel.

`DirectIntentProbe`: old 3/24 samples classified VERTICAL during an overall diagonal rail swipe and 3.772 slots transport; new 0/24, 5.717 slots; zero launches in either case.

## Video-derived loops

For each plausible px/dp scale, measure **reverse travel after the recognizer first acquires rotary winding**. The ambiguous initial moments are reported separately in the complete replay output rather than hidden.

| Approximate path | px/dp | Old reverse slots | New reverse slots |
|---|---:|---:|---:|
| Fast loop | 1.40 | 5.50 | 0.00 |
| Fast loop | 1.46 | 11.61 | 0.00 |
| Fast loop | 1.55 | 11.20 | 0.00 |
| Small loop | 1.40 | 3.47 | 0.00 |
| Small loop | 1.46 | 2.68 | 0.01 |
| Small loop | 1.55 | 3.64 | 0.00 |

No new sample reverses by more than 0.15 slots after acquisition. Initial lateral displacement still precedes recognition on some starts; the user-visible touch marker does not reveal the exact underlying raw samples. Do not equate this replay with a verified handset fix.

## Existing recognition holdouts

- 360/360 deliberate command paths select the intended detent, 405/405 negatives without premature launch.
- 637/637 eccentric after-pause confirmations, including 206 independent directional cases with no wrong direction or weak total rotation.
- 240/240 variable loops confirm after a pause, no unintended launch.
- 75/75 ambiguous no-pause tangent-to-confirm trials launch and agree with the displayed preview; 74/75 are within one detent of the synthetic pre-turn reference (one differs by two, versus 75/75 in 0.5.0). This case is a continuous tangent with no explicit reversal; it is not evidence of a wrong real-device launch. Kept the strong scrolling fix and avoided aggressive speculative rewinding merely to match this constructed reference.
- All four prior recorded hybrid horizontal passes have no wrong-direction sample or unintended launch.
- Previously failed upward recording fires once at 2.100 s in each of the three coordinate scales; exact intended app cannot be established from marker extraction.

`run-history.sh` runs the historical harnesses and new transfer probes. Only old fixture prepositioning is slowed so it remains away from list bounds under the higher gain; measured test paths and target assertions remain unchanged. Existing unit tests that asserted a former fixed transport ratio or maximum glide were updated to preserve slow placement and compare speed-dependent movement against the new explicit targets; safety and sampling-rate checks are retained.

## Native verification

Final Gradle :app:testDebugUnitTest with visualQa=true and android.useAndroidX=true: **102/102 passed**, zero failures/errors/skips, including the previously verified MotionEvent/native Canvas tests and four new adaptive transfer tests. This validates the source candidate only. No APK assembled for this feedback turn; true device touch feel and display-frame timing remain to be checked.

## Inside one continuing contact

`ContinuousGain.java` compares equal 40dp slow and fast segments (400ms and 80ms), with a small pre-acquisition stroke and no lift between segments. Slow→fast: 2.224→5.833 slots. Fast→slow: 5.825→2.517 slots. Both held pauses drift exactly 0.000000 slots. This validates that acceleration responds to speed changes during one contact, not solely separate strokes or release inertia.
