# Raised ring and natural edge blending — 2026-12-23

Tested source: 13bbf5d5450aa044742945a38dcdaec1ff7791f2.
Gradle 8.10.2 / SDK 35 / JDK 17, NATIVE Robolectric Canvas with actual Activity/View. Command: `gradle -PvisualQa=true -Pandroid.useAndroidX=true :app:testDebugUnitTest`.
**43/43 tests pass**: 42 logic and 1 native visual regression. The native regression also measured the outer 4dp strips of the scrolled ring against the current background (max absolute RGB-channel difference ≤8). 
Default track lift 148dp (previous 116dp), calibrated full-screen input anchor stays X=50%, Y=75.9277%. The visual ring center remains beyond the physical display. Fixture slot pitch ≈10–11°. Whole-icon opacity is smooth by edge proximity, then the separate eased spatial mask (about 49dp on 411dp-width) fades the remaining pixels into the current composited surface. Previous cutoff slivers disappear at snap points; partial entries remain visible farther inside the display and gradually merge instead of cutting off hard.
Reviewed native frames: [opening](02-expanded-first.png), [scrolled](03-expanded-scrolled.png), [in-flight entry](07-entry-in-progress.png), [direct re-grab](08-direct-track-regrab.png). Generic high-DPI app icon fixtures, not device-installed apps. No APK built or packaged and no physical handset test.
