# Independent circular belt verification — 2026-12-23

Tested source revision: 0481c72e0c4c77084527df5d6f1638e5874dfd33.

## Checks
Gradle 8.10.2, JDK 17, AGP 8.8.2, Kotlin 2.0.21, Android SDK 35.
Command: `gradle --offline -PvisualQa=true -Pandroid.useAndroidX=true :app:testDebugUnitTest`.
**38 tests passed; zero failures/errors**: 17 existing gesture, 9 ring geometry/interaction/motion, 5 calibrated anchor, 2 ordering, 2 search, 2 legacy icon contrast, 1 real Android Native Canvas/Activity regression.
- Ring layout verified for six viewport sizes. Its rotation origin is outside the physical display even with navigation inset; the screenshot-calibrated input origin stays independent. Constant chord pitch, mirror symmetry, tangent angles, hit-band, direct one-slot drag/reversal, radial confirm and reduced-motion snap covered.
- Native test uses actual Activity and WheelView with touch events: screenshot-derived fingerprint positioning (1px tolerance), initial hold/open, thumb scroll, physical track re-grab with one slot of reverse angle (0.035-slot tolerance), close, calibration, debug, search.
- Author visual review rejected the washed-out first fixture and redundant debugging metadata. Final stage uses representative high-DPI generic launcher assets, actual original app icons remain runtime inputs. Only pale transparent legacy icons get limited contrast correction. The center label stays fixed, and edge fade is a horizontal mask over a narrow drawing layer.
- Actual rendered frames: [first expansion](02-expanded-first.png), [scrolled](03-expanded-scrolled.png), [entry](07-entry-in-progress.png), [direct track re-grab](08-direct-track-regrab.png), [exit](09-exit-in-progress.png). These are Android Native Canvas test fixture screenshots, not concept art or a Redmi device capture. Do not equate visual frames with real-device refresh/latency testing.
- The default lab geometry for a 411dp-wide portrait viewport: ~58dp icon, 16dp gap, ~11–12° slot pitch, lateral sag ~29dp two slots from apex, on-screen apex approximately 116–120dp above fingerprint. All geometry except calibrated input anchor adapts to screen dimensions; actual parameters available in debug UI.

No APK was assembled, signed, installed or released. User explicitly requested source-only iteration.
