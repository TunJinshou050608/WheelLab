# Gesture intent and motion regression — 2026-12-23

Source tested: 1eca42eb6079d073e28131a4ef9c8cd4d1359dbd.
Baseline for differential test: 6e79ca32cde59dc09560484a5c85d3b391f7e936 (edge-polished build, before the gesture engine rewrite).
No APK assembled, signed, installed or released.

## Full regression
Gradle 8.10.2 / Android SDK 35 / JDK 17 / Kotlin 2.0.21 / API35 Robolectric Native Canvas.
`gradle --offline -PvisualQa=true -Pandroid.useAndroidX=true :app:testDebugUnitTest`: **56 tests, zero failures/errors** (55 pure logic, one real Activity/View native-rendered test). Includes 10 replay tests and 3 seeded stress tests covering 120 deliberate swipes, 135 jitter/diagonal/orbital counterexamples, and 3 pause/redirect trajectories, in addition to the existing individual gesture/ring tests. The native test passes actual MotionEvents (including history), proves the selected app is held during a partial vertical confirmation, then proves that a horizontal redirection returns to scrolling without launch/close. Existing anchor calibration, direct ring drag, edge pixel mask, ordering and search remain verified.
- Native snapshots: [entry](07-entry-in-progress.png), [vertical preview](10-confirm-preview.png), [redirected](11-redirected-motion.png), [exit](09-exit-in-progress.png). Generic fixture icons; no phone data, not Redmi device captures.

## Independent holdout comparison
[Holdout.java](Holdout.java) uses independent seeds 7143, 15831, 28041, separate from the stress-grid seeds used during tuning. It generates continuous eased trajectories and samples them at 17, 8, 4ms steps (roughly 60/120/240Hz). It includes two cases: 360 intended vertical actions with varying stroke duration, drift, tremor and preceding thumb scroll; 405 no-launch counterexamples (jitter, diagonal, orbital). No user touch traces were collected.

| Engine | Correct actions / 360 | Wrong application | Miss | Multiple | False action / 405 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Baseline | 333 | 24 | 3 | 0 | 0 |
| Revised | 360 | 0 | 0 | 0 | 0 |

Baseline was read from the exact recorded repository revision (WheelEngine.kt and RingTrack.kt verified by blob SHA) and compiled independently. Revised holdout was repeated against Gradle's actual compiled Kotlin debug classes after the final motion refinement. The holdout harness is standalone Java using the Kotlin runtime; compile against the corresponding engine classes and run with those classes plus the Kotlin stdlib on the classpath.
This is a synthetic controlled comparison, not a claim of real-user recognition accuracy, haptic feel or hardware frame latency.

## Motion
Analytic critically damped spring preserves position and directed velocity across release/retargeting, with monotonic detent settling and bounded direct-grab projection. Input velocity is time-normalized and the direction-change guard is displacement-based, not a timer. First opening visibility reaches about 49% at 40ms and 100% at 140ms while spatial settling lasts 220ms; entry interruption carries both actual position and velocity. Exit is 140ms; reduced-motion mode settles immediately. Stops do not launch apps; vertical threshold crossing commits only the captured selection. Real device iteration remains necessary once the user requests a new package.
