# Independent touch-delivery and visual regression — 2026-12-23

Tested source commit: `80ceb8d1f367fcd1abc5596509ea90d6bcef481a`. Prior revision: `2707e3d73d5a06b404c8b196df739c52e3b16bd5`.

## Findings and changes

1. Android can emit movement events with identical coordinates (e.g. pressure changes), or with no events while paused. The previous recognizer tracked only the latest event time. A partial confirm attempt followed by a pause and another partial attempt could activate in one delivery mode but not the other. Separate actual-motion time from event ordering; no refresh from identical coordinates, reset paused evidence on renewed motion. Release checks the time of last movement rather than last delivered event.
2. A quick tap followed by a deliberate long press formerly prevented hold recognition, as it was treated as a pending double tap. A continued second contact can now become a hold; only two brief qualified taps search.
3. An incidental touch on blank space interrupted the settling frame callback even though it did not belong to the wheel. Only interactive contacts now interrupt free motion; unrelated contact/cancellation does not freeze it.
4. The terminal touch coordinate now qualifies taps, so a displaced final point is not mistaken for a double tap. The release itself still cannot confirm a launch. Cancellation and additional pointer contact cannot confirm.

References: [Android motion events](https://developer.android.com/reference/android/view/MotionEvent), [touch and pointer movement](https://developer.android.com/develop/ui/views/touch-and-input/gestures/movement), [multi-touch gestures](https://developer.android.com/develop/ui/views/touch-and-input/gestures/multi). Existing motion design remains documented in DESIGN.md.

## Evidence

- **62/62** full Gradle tests passed, including 57 pure logic tests, four actual WheelView event-adapter tests and one actual Activity/View native Canvas test. No failures, errors, or skipped tests. SDK 35, JDK 17, Gradle 8.10.2, Kotlin 2.0.21 and Robolectric 4.14.1. 
- Old engine independently compiled from the verified previous source, then tested with the updated pure tests: two reproduced failures (pause semantics and tap-then-hold). Both pass after the correction.
- Actual WheelView receives identical turn–pause–confirm paths as individually delivered moves and batches with historical samples, with or without stationary updates. All four deliveries choose the same fake destination once. Additional tests exercise cancel, second pointer, terminal tap displacement, tap–hold and unrelated contact during real settling. No app was opened on a physical device.
- Re-ran the unchanged independent 765-trajectory holdout from QA/gesture-2026-12-23 against Gradle's final compiled debug classes: 360/360 correct deliberate actions, 405/405 negative paths without unintended action, no wrong target, misses, or duplicates.
- The actual native Canvas test regenerated eleven frames. First expanded, scrolled, confirm-preview, and redirected screenshots are pixel-for-pixel RGB identical to their previous counterparts. No gratuitous change to the fingerprint anchor, icon geometry, spacing, double edge blend or animation styling. Existing visual edge-mask and spring continuity tests remain green.

The detailed aggregate is in [results.json](results.json). These are simulated Android dispatch and native Canvas checks, not physical phone latency, haptics, or real user trajectory data. No APK assembled, signed, installed, or released.
