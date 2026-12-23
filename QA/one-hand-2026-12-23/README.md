# One-handed thumb-path and direct-track adaptation — 2026-12-23

Final tested source: `fc3510121c9d54368a928ba71db690d91d33dc0d`.
No APK was assembled, signed, or installed for this source revision.

The user's 44-second handset recording of 0.2.0 revealed actual eccentric, nonuniform thumb loops triggering app-launch confirmation and erratic mode transitions. The recording is private and is not committed. Four approximate relative geometric trajectories were derived from the visible touch indicator, with scale estimated from the display and missing video samples interpolated, and replayed through both the recognition engine and actual Android WheelView. These are not raw MotionEvents from the handset. The unchanged 0.2.0 engine reproduced an unwanted Close on one of the derived curved paths. The revised source passed all four, including launch/close protection and actual View dispatch.

## Design
- Physical anchor unchanged at screenshot-calibrated full-display fraction. Effective circle radius enlarged from 29 to 46 dp (area 2.52×), with unchanged hold qualification and displacement cancellation. Calibration explicitly shows the true heat zone and labels stay clear of it.
- Distance-resampled spatial path history and short/long chord curvature identify a locally moving thumb orbit, not an exact circle around the physical anchor. Stabilize winding direction; reverse on deliberate backtrack or repeated distributed opposite curvature. Bounded tangential transport responds to actual movement, rather than fixed-radius angular amplification. Use recent consistent trajectory, radial/shape departure and spatial envelope to distinguish confirmation; continuous uncertain curves are not actions. A stable micro movement followed by a distinct straight command preserves the chosen app. Recognizing a straight departure retrospectively preserves the earlier detent and eases preview to that selection if needed.
- Slow direct belt drag remains geometric 1:1; continuous, time-normalized speed gain rises smoothly over 310–1100dp/s, up to 2.05×; no dependence on unreliable touch pressure; bounded projection up to eight extra slots and existing critical spring. Cancel, multitouch, incidental contacts and release alone remain non-launching.
- One-handed environment: offset landing, transient tremor, variable speed, smooth curved thumb trajectory and short pause/redirect are deliberately exercised. Android permissions and existing visible ring geometry remain unchanged.

## Verification
Final Android SDK 35 / Kotlin 2.0.21 / Gradle 8.10.2 / JDK17 / Robolectric suite: **70/70**, 62 logic + 7 actual WheelView adapter tests + 1 native Android Canvas test. Tests include offset hold, confirm from actual landing point, direct speed gain, four replayed video paths, jitter, cancellation, background contact, historical batch equivalence, geometry and edge blend. The latest change moved calibration text away from the larger hit circle; all tests re-run after that change.

The following standalone harnesses were re-run against Gradle's final compiled classes:
- Prior holdout: 360/360 deliberate actions correct, 405/405 negatives without unwanted actions.
- EccentricHoldout (tuning grid): 180 loops, 0 unwanted actions, 180/180 correct after-pause confirms.
- EccentricIndependent (separate reachable-start seed): 251 loops, 0 unwanted actions, 251/251 correct after-pause confirms.
- EccentricDirection (reachable starts, mid-list, additional direction stress): 206 loops, 0 unwanted actions, 0 wrong net direction, 206/206 correct after-pause confirms. One simulated loop had less than one slot of net travel, despite correct direction. Largest transport step 1.09 slots in that harness.
- Same two-slot physical direct movement: 720ms → 2.000 slots before release; 300ms → 2.204; 140ms → 3.471; 90ms → 3.716. Settled outcomes 2, 4, 8, 10 respectively under the test's release timing. These are controlled simulation results, not measured handset framerate or physical haptic feedback.

Raw aggregate: [results.json](results.json); reproducible [replay output](replay-results.txt). Native fixture captures: [calibration](04-calibration.png), [scrolled belt](03-expanded-scrolled.png), [confirm preview](10-confirm-preview.png). Icons in screenshots are generic fixtures, not user app inventory.

Remaining: actual handset testing of new source for grip variation, personal speed preference and visual/motor feel. No results claim perfect recognition of physically ambiguous intent, nor actual hardware latency.
