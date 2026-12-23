# Motion design and physics review — 2026-12-23

The owner reports coarse animation and incorrect intuition about friction and scrolling. The latest distributed APK remains 0.3.0. This is a source-only redesign following the tested feedback/contact-continuity checkpoint.

## References and interpretation

- [Apple Designing Fluid Interfaces, WWDC18](https://developer.apple.com/videos/play/wwdc2018/803/): treat the user's gesture as the source of motion, preserve speed through the transition, predict an endpoint from momentum, make the result interruptible and redirectable.
- [Apple HIG: Motion](https://developer.apple.com/design/human-interface-guidelines/motion): brief, purposeful, natural response, do not use animation to obstruct an action.
- [Google Android: Fling animation](https://developer.android.com/develop/ui/views/animations/fling-animation): a friction force proportional to velocity. [Spring physics](https://developer.android.com/develop/ui/views/animations/spring-animation): spring displacement, velocity and damping describe a different mechanism.
- [Material 3: Motion system](https://m3.material.io/styles/motion/overview/how-it-works): separate spatial motion from effects; initial velocity, stiffness and damping are distinct inputs.

The following is our design applying those principles to this nonstandard shallow ring, not a claim of reproducing Apple or Google private parameters.

## What was structurally wrong

1. The released velocity was attenuated even for a fresh lift. The prior coast integrated friction until a speed threshold, then handed its state to a separate critically damped spring with a velocity clamp. This changed the force law and sometimes the visible speed arbitrarily.
2. Selection coordinates were clamped directly at both list limits. That made a moving belt hit an invisible hard wall, with no mechanical explanation for the abrupt stop.
3. Entry was an extra angular index offset independent of the touch engine. Retargeting the entry while dragging could shift the belt horizontally below a stationary contact. The focal label and belt were not a single visual pose.
4. Timed asymptotic transforms were forcibly ended at a timer, while the entry/exit spatial and opacity states were not fully coherent.

## Model

- **Contact:** no friction while dragging. Keep existing tested intent recognition and speed-sensitive transmission between the thumb/direct ring and slot coordinates. Independent evidence freshness is one-sided, retaining the measured velocity of a fresh lift and smoothly expiring it if held still. A new grab interrupts at the visible position.
- **Release:** use the measured post-gear velocity; friction projects a natural endpoint, then a nearby integer detent is the target. In the common unobstructed case the rate is ( |v_0/(x_{target}-x_0)| ), making the critical-spring solution exactly exponential to the predicted detent without a discrete friction/snap handoff. The final half-detent is a finite quintic landing carrying position, velocity and acceleration through to zero, if the curve is monotone. Very small placement motions use a critical spring with their actual initial velocity, not a forcibly clamped impulse. Stopped fingers settle where chosen.
- **Boundary:** selection stays clamped to an existing application. Display-only rubber compression has a unit initial derivative and bounded magnitude (0.44 slots); reverse movement immediately consumes only the visible compression. A free flight that reaches an actual list end analytically carries its impact velocity into a viscously damped elastic compression. Position, velocity and acceleration agree at the impact and peak. It then returns once without selecting nonexistent or adjacent items. Unbounded raw overdrag is not accumulated.
- **Presentation:** the complete icon rail and label approach vertically by a subtle fraction of icon width (rather than rotating the index in secret). An independent opacity effect reveals promptly and does not brighten when dismissed. Spatial interruptions retain pose, velocity and acceleration. The focal label dims mildly between detents and stays legible on confirmation. All slot centers lie on the same physical rail. Haptics remain tied to actual selection change, not the animation timer.
- **Timing:** analytical curves use elapsed time, not the number of frames; endpoints are exact and stationary states are not continuously redrawn. Reduce Motion preserves the pre-existing immediate settle behavior.

## Acceptance

Check the original 84 regressions, plus analytic continuity of position/velocity/acceleration at capture and edge compression, monotone finite free-flight landing, bounded reversible overdrag, immediate regrab, frame-rate invariance, monotonic opacity after closing and continuity of open/redirect/close; run prior intent holdouts and the approximate video-derived horizontal replay unchanged (with stationary pre-positioning to keep the fixture comparable). Inspect actual Android native Canvas entry/edge/exit captures. Do not claim a phone-perceived feel or timing from simulator output alone. Do not assemble an APK without the user's instruction.

## Numerical release profile

`MotionProfile.java` drives the same 2.5-slot, 256 ms direct rail stroke and samples displacement every 5 ms. Three source versions are kept distinct: `installed-0.3.0-flight.csv` is the old distributed version's engine; `baseline-flight.csv` is the immediately preceding **unbundled** feedback model; `candidate-flight.csv` is this trajectory. These are engine measurements, not a physical phone recording.

The unbundled baseline switched from INERTIA to SNAP at 415 ms and accelerated again from about 2 to nearly 7 slots/s. At 730 ms its final threshold introduced a visible-coordinate step. The redesign preserves the same 3.452-slot travel for this fixture and ends at 875 ms. Finite differences over 5 ms intervals show the greatest acceleration step before the final 25 ms is approximately 151.30 → 1.23 slots/s². The new velocity is monotonic; the final segment reaches exactly the detent with zero velocity and acceleration. The slightly different initial velocity estimates reflect the fresh-lift evidence handling. This is a comparison of the exact fixture, not a device frame-time measurement.

The installed 0.3.0 engine additionally had a peak post-release speed of 21.05 slots/s after a first 5 ms interval at 16.20 slots/s, and stopped at 360 ms in this fixture (2.452 slots of post-release travel). The gray trace in the separately shared graph was the later *unbundled* coast+snap model rather than the installed APK. The latest candidate never accelerates again during the measured in-bound flight.

The 7 new pure motion tests include a matched fresh-lift versus stationary-hold check at identical displayed positions for all three contact modes, reverse re-grab, finite analytic capture, edge compression and C2 matching, frame-rate independence, reveal/exit pose and monotone-opacity checks. Existing recognition holdouts retain 360/360 actions, 405/405 negative trajectories, 637/637 no unintended action and after-pause confirms, 240/240 variable loops, 75/75 quick swipe confirms within one detent and 0/0/0/0 wrong horizontal directions across the previously scored video suffixes. No change in recognizer thresholds was needed.

Selected simulated rapid-release measurements (prior unbundled source → current): horizontal thumb 4.89 → 5.89 additional slots, thumb orbit 11.64 → 11.64, direct rail 3.45 → 3.45; the changed shapes of these trajectories, not simply larger travel, are the primary result.

Final native test run: 91 tests, 0 failures/errors/skips. Canvas verifies that the icon rises without changing its x coordinate, that edge compression doesn't select nonexistent items, and that closing from a fractional detent retains the precise rail and label appearance. A full-size before/zero-time close rail crop differs by at most one 8-bit RGB quantization level (no displaced edge). The paired fresh-release/held-stop test and every prior contact/gesture test pass. The APK remains unchanged; no assemble/sign task was run.
