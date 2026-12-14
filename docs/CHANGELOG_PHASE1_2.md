# Phase 1.2 changelog

- Fixed the missing `java.util.Locale` import in `MainActivity.kt`.
- Corrected the Jetpack Compose `verticalScroll` import after the first real Kotlin compile surfaced the wrong package.
- Added GitHub Actions Android build and QA workflow for hosted JDK 17 / Android SDK 35 / Gradle 8.9 builds.
- Added repository bootstrap extraction with SHA-256 verification; source is now expanded as normal repository files.
- Added APK existence verification and SHA-256 checksum output to the build artifact.
- Updated Android version metadata to `versionCode 3`, `versionName 1.0.2-phase1.2`.
- Kept processing local-first; no `INTERNET` or `MANAGE_EXTERNAL_STORAGE` permission is introduced.

## Validation

- Java core tests: 8/8 passed locally and in GitHub Actions.
- Project/privacy static checks: passed locally and in GitHub Actions.
- Android Debug APK build: passed in GitHub Actions run [49263438715](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49263438715).
- APK SHA-256: `2759197ca151bf50e4cbe9440e296970ccfcb4da21f216e1ac4f94bc7cf6af8e`.
- Device/emulator runtime tests: not yet performed.
