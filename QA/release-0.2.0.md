# WheelLab 0.2.0 — release build and signer continuity

Source: 270c863a86a16d1d30fc294f33cc8e69dbd471e8. Package: com.wheellab.app, version code 2, version name 0.2.0, minimum SDK 29, target SDK 35. The release variant was built with Gradle 8.10.2, JDK 17, Android SDK/build tools 35 and Kotlin 2.0.21. Release lint-vital and 57 logic tests passed; prior full suite (62 tests including actual Android View adapter and Canvas) and 765 holdout trajectories passed against the same application source before the version-only bump.

- Unsigned APK SHA-256: cbce235f8a3378fce209270da13938e4c2272330a3767b9e20325ef122f5c171
- Delivered APK SHA-256: b1b38a559afa3ecbfbdc31233cfe8fea2df39b9830f0cf6448eb0b231392496e (2,176,097 bytes).
- New release certificate SHA-256: 297b3baa3aca316f15c82eddf0dcbb06af6347f12ae448574c07798ddacb102e. RSA 3072, validity through 2054.
- apksigner verified v3 across supported OS range and independently verified v2 on the older verification range. APK ZIP entries compared byte-for-byte before and after signing, including manifest, DEX and resources. Unsigned APK zipalign check succeeded; no uses-permissions, ordinary MAIN/LAUNCHER activity and no HOME role.
- The old signer was unavailable. User explicitly chose original package name and manual uninstall of the old version before installing this APK. No uninstall or install was performed by the assistant.
- New key generated and retained on the user's Mac in a dedicated private folder (directory 0700; keystore and randomly generated password file each 0600). No key or password was uploaded or committed, and signing took place on the Mac. Subsequent releases must use this same key; if unavailable, stop rather than silently generate another one.
- The signed APK is retained on the user's Mac and was attached to the user's private chat. No device performance or installation is asserted.

The signing process uses an aligned unsigned release artifact and official Android build-tools apksigner. Keep the private folder backed up on the Mac; verify signer fingerprint against this record before each delivery. Never upload private signing material to GitHub or Library.
