# WheelLab 0.4.0 — 2026-12-23

- Build source commit `45884c0a43a3a68b7a46ca66d19bcdbb3edbca5d`; version-only change from fully accepted `b0f1d974e7c22a64e6a64aaea68bc181290eb256`.
- com.wheellab.app, versionCode 4, versionName 0.4.0, min SDK 29, target SDK 35, normal launcher MainActivity. No requested permissions or debug build flag.
- Gradle `:app:testDebugUnitTest :app:assembleRelease` succeeded; release lint, ZIP CRC and 16 KiB-aware zipalign checks passed. 80/80 unit regressions. The unchanged functional source passed all 91 (80 logic + 11 native/Android adapter) in its preceding acceptance run.
- Independent replay against the actual release compiled classes matches the accepted results (including 877 irregular/variable loops, 75 video-independent quick swipes, four hybrid horizontal suffixes and identical sampled release motion profile). See release-replay.txt. The real-device hand feel is not yet independently verified.
- Unsigned size 2222345 bytes; SHA-256 `a1e2ae8801915553117d11c1a7971da9d3362bc4450708560ad28e5902e36e1c`.
- Signed size 2229345 bytes; SHA-256 `5fd72c157f0b2ca73438b9cea567df92c31afb3f5dd935249c1c99317e30e5bc`.
- Certificate SHA-256 `297b3baa3aca316f15c82eddf0dcbb06af6347f12ae448574c07798ddacb102e`, same certificate as 0.2.0 and 0.3.0. APK v3 verified for declared min SDK, v2 separately verified with min 24/max 27 override. All ZIP entry bytes of signed and unsigned archive identical. Private key remains on owner's Mac.
- APK delivered privately; existing 0.3.0 can be upgraded in place with app settings retained. No uninstall or device-side install performed by the assistant.
