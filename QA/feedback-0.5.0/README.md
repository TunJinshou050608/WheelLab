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

`loop-fast.csv` and `loop-small.csv` contain short relative trajectories approximated by detecting the moving gray touch marker in the first part of two videos at 60 fps. The marker is not raw touch telemetry; dense overlapping traces and compression cause position ambiguity. Test three plausible px/dp scales. Do not use these digitized trajectories as exact device latency or force measurements. `MotionTransferReplay.java` also gives repeatable controlled speed/zone comparisons from an interior list position. Functional changes are pending regression acceptance.
