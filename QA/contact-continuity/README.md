# Contact continuity and diagnostic trail (2026-12-23)

From the 17:55:47 screen recording and user feedback, the old diagnostic line visibly retains only a trailing portion during long rotary strokes. The source had a hard FIFO cap of 240 MotionEvent samples, corresponding to roughly 2 seconds at 120 samples/s (or about 4 seconds at 60 samples/s). That is a concrete application-side reason for the older part of a continuous path disappearing. A screen recording is not a raw input log: the presence/absence of actual Android ACTION_CANCEL or additional pointer IDs cannot be proved from the video.

## Changes

- Separate diagnostic trail from gesture recognition. Keep the start and end of a contact, skip subpixel duplicates, compact the interior at a bounded 8192 samples instead of deleting the front. Render one continuous cached Android Path, rather than separate line segments.
- Capture stable primary pointer ID; request the parent not intercept a valid gesture. An incidental secondary contact pauses commands without stealing the original ID or erasing the trail. When the extra contact leaves, rebase tracking at the latest primary position, preserving selection. Lifting the primary or receiving ACTION_CANCEL never transfers the gesture to another finger and never launches.
- Retain the trace if the system cancels or the primary ID disappears, and display the actual state in debug mode. A new deliberate touch starts a new trail, as before.

## Verification

Pure Kotlin trail tests: 1600-point retention, 2000-point bounded compaction preserving start/end/order, 20000 stationary samples without growth. Native View tests dispatch 960 samples in real batched MotionEvents, check ownership and trace continuity, simulate secondary-down and secondary-up, ensure primary re-grab can scroll and deliberately confirm, and check that the primary lifting never hands off a stale gesture. Existing cancel/no-accidental-launch and Canvas tests remain.

Result: all 84 Android tests completed successfully (including the three added pure trail tests and three actual View contact-delivery tests; no failures, errors or skips). Prior 78 tests remain green. This verifies app-side handling with controlled input, not the physical phone's stream. No APK assembled or signed.
