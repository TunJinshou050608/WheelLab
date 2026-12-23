# Fingerprint anchor calibration — 2026-12-23

Source revision tested: 21b8b48c8266a2eb239cb00a97e8c4e50591b8e5.
Reference screenshot 943 × 2048; approximate grey-circle centre (471.5, 1555), normalized (0.5, 0.75927734375). Coordinates are relative to the complete display, not the application canvas. The implementation uses window/display bounds and the actual canvas location, with a real-display fallback for empty window metrics. Existing non-default manual calibration is preserved; reset restores the reference anchor.

Verification: Gradle 8.10.2, JDK 17, AGP 8.8.2/Kotlin 2.0.21, Android SDK 35. Ran `gradle --offline -PvisualQa=true -Pandroid.useAndroidX=true :app:testDebugUnitTest`; **27 tests, zero failures, zero errors** (17 gesture, 2 order, 2 search, 5 anchor, 1 native Android Canvas/Activity regression). The real view was tested for screen-space center (1 px tolerance), hold/open, scrolling, calibration, debug and search. The [calibration screenshot](visual/calibration-reference-2026-12-23.png) is a 1080 × 2424 native-rendered test fixture, not a Redmi device screenshot. Approximate on-screen center (540, 1839); the UI's 74% label reflects the local canvas fraction after the header.

No APK built, signed, installed or released in this step. Actual handset fit remains to be checked when the user requests a new package.
