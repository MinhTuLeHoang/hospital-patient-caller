# Project Agent Rules (`hospital-patient-caller`)

## 1. Version Bump Before Merging to `master`
- **Mandatory:** Every PR/merge targeting `master` **must** bump both `versionCode` and `versionName` in `app/build.gradle.kts` (`android.defaultConfig`):
  - Increment `versionCode` by `+1` (integer).
  - Increment `versionName` following SemVer (e.g., `1.0.0` -> `1.0.1` for patches/fixes, `1.1.0` for features).
- GitHub Actions uses `versionName` to tag the GitHub Release (`v<versionName>`) and name the APK asset (`hospital-speaker-v<versionName>.apk`).
- **Keep 3 Latest Releases:** The CI workflow (`.github/workflows/android-build.yml`) must always retain only the **3 latest GitHub Releases** and automatically delete older releases/tags so release storage stays clean while keeping the last 3 APK builds permanently available.
- If `versionName` is not bumped, creating a new Release with an existing tag would overwrite or fail, and Android will reject downgrading if `versionCode` is not incremented.

## 2. Architecture & Performance Priorities (Ordered)
- **Optimization Priority Order:**
  1. **Runtime Performance** *(highest)* — Smooth UI, non-blocking Main Thread, low audio latency, Zero-Allocation DSP/audio loops (reuse pre-allocated `ShortArray` buffers).
  2. **Cold Start Speed** — Lazy-init heavy engines off the Main Thread; fast first frame.
  3. **App Size** — Keep APK lean (R8 minify/shrink, minimal dependencies).
- **Tech Stack & Flexibility:**
  - Current baseline: Android Native (Kotlin + Jetpack Compose, `minSdk = 28`, `targetSdk = 35`, Manual DI).
  - **Not restricted to pure Kotlin:** Any technology (e.g., Rust, C++/NDK, JNI) may be proposed and adopted whenever it measurably improves the priority targets above.
- **Configuration:** Preserve Zero-Hardcode configuration via `AppSettings` (`SettingsRepository`).
