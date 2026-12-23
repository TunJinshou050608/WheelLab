# Physical feedback after 0.3.0 (2026-12-23)

This is source-only QA for the next iteration; version 0.3.0 remains the last distributed APK.

The reported problems are partial up/down intent moving selected icon subpixels off the belt; deliberate up swipe sometimes requiring too much travel; abrupt braking on release; and horizontal reversal after rotary input retaining an inappropriate prior winding.

## Test design

- `FeedbackRegressionTest`: mirrored circle-to-horizontal, offset horizontal starts, horizontal-to-circle, release from thumb translation/rotation/direct belt and stationary release.
- Older deterministic suites and holdout runners are retained. The holdout setup's pre-positioning release is delayed from 210ms to 350ms to leave the same start detent under the new inertia, rather than accumulating new momentum while trying to position the fixture. No scoring conditions or tested motion curves are altered.
- `VisualQaTest`: selected icon pixels are compared between a resting capture and a tentative vertical candidate in the actual Android Canvas, including the unchanged screen anchor.
- `contact-path.csv`: approximate normalized coordinates digitized from the user's 38.968-second 720×1280 recording with a 30fps resampling and estimated 1.46 px/dp. Only coordinates and relative times are retained, not the video, pixels, apps or identifiers. For directional scoring we use four suffix starts of the horizontal period (6600, 6700, 6800, 6900 ms relative to the extracted track) preceded by one controlled loop ending at the first marker. It is a hybrid replay, not a reconstruction of the exact original gesture, and cannot represent high-rate MotionEvents or prove real phone behavior. The early complete extracted trace contains dropped/ambiguous samples and was not treated as ground truth.

## Design

- Track remains geometrically fixed. Vertical intent does not translate icons off the belt, and tentative progress cannot immediately dim the neighboring icons.
- Horizontal ownership and winding are distinct: the ring uses horizontal displacement once a sustained straight corridor is proven, while a latent orbit estimator continues to follow the underlying motion. A sustained non-horizontal chord ends the horizontal mode; stationary pauses clear it.
- Earlier confirmation is allowed only when a straight exit leaves a previously observed closed curve's envelope. Incomplete or uncertain orbits retain the conservative confirmation gates.
- Both contact zones hand off measured velocity to exponential decay, then settle into a detent. A held/stopped finger does not coast. Re-grab interrupts motion at the visible position. Default damping moves from 5.8 to 4.6; custom values are preserved.

Reproduce the local logic and holdout tests with the original Java harnesses, compiling the current engine against the Kotlin standard library. For comparison, copy each one-hand/quick-confirm harness to a temporary directory and alter only the seed-release timing as described:

```sh
sed -E 's/(release\([^)]*\+)210\)/\1350)/g; s/release\(210\)/release(350)/g' original.java > temp.java
```

Run the normal Android + native Canvas test task with `-PvisualQa=true` and the pinned SDK/JDK from the project README. No APK needs to be assembled to run these regressions.

## Measured comparative checkpoints

- Previous-release horizontal hybrid replay at four starts: 29, 27, 27, 27 opposite-direction samples. Current candidate: 0, 0, 0, 0. The longest recorded suffix has 73 scored same-direction moving samples. Relative positions do not describe a real-device accuracy percentage.
- 75 quick confirmations: 75 trigger, 75 within one detent of the pre-departure selection, 75 preview/destination matches, 49 exact (same as 0.3.0). Mean travel from intended departure: 68.5 → 61.7 dp. 26 cases differ by one adjacent detent; no claim of flawless intent recognition.
- Existing general holdout: 360/360 intended actions, 405/405 negative trajectories do not act. Irregular ellipse sets: 637/637 no inadvertent actions and 637/637 after-pause confirmations. 206-direction subset has zero backwards full-loop outcomes; one low-net-motion synthetic loop remains.
- Native Canvas validation at the prior checkpoint shows identical selected icon pixels before and during a 20dp tentative vertical stroke. Final source is re-run at Android entry point prior to merging.
- Additional independent 240 variable-size two-loop trajectories: 0 false launches or closes, 240/240 deliberate after-pause confirmations (baseline also 240/240).
- Simulated rapid releases after 256ms physical strokes: horizontal thumb +4.89 detents, loop +11.64, direct belt +3.45, against -0.11, -0.36, +2.45 respectively in 0.3.0. Settling spans about 0.74–1.01 seconds instead of 0.21–0.36. Values are conditional on the exact fixture, not general promises.

Final Android entry-point validation: 78/78 tests, including actual batched MotionEvent adapter and Android Native Canvas pixel comparison. No APK assembled or signed.
