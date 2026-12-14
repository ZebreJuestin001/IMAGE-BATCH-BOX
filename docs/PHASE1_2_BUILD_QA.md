# IMAGE BATCH BOX V1.0.2 — Phase 1.2 Build & QA Report

Date: 2026-12-14

## Scope

- Review and repair the Phase 1.1 Android source and build configuration.
- Add a reproducible GitHub Actions Android build workflow.
- Execute core tests, privacy/static checks, and a real hosted Android Debug APK build.
- Download and verify the resulting APK artifact.

## Source corrections

- Added the missing `java.util.Locale` import used by the UI byte formatter in `MainActivity.kt`.
- Corrected the Compose `verticalScroll` import to `androidx.compose.foundation.verticalScroll` after the first real Kotlin compilation identified the wrong package.
- Explicitly declared `androidx.activity:activity-ktx:1.9.3`.
- Updated Android metadata to `versionCode 3`, `versionName 1.0.2-phase1.2`.

## Successful GitHub Actions build

- Repository: `ZebreJuestin001/IMAGE-BATCH-BOX`
- Workflow run: [49263438715](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49263438715)
- Commit: `5f53bbbad289fb90857a2c78d8c4f5d92202b244`
- Runner: GitHub-hosted Ubuntu, JDK 17, Android SDK Platform 35 / Build Tools 35.0.0, Gradle 8.9.
- Result: **SUCCESS**.
- `:app:assembleDebug`: **SUCCESS**.
- APK verification and SHA-256 generation: **SUCCESS**.
- APK artifact upload: **SUCCESS**.
- Build-report artifact upload: **SUCCESS**.

## Test results

| Check | Result |
|---|---|
| Dependency-free Java core tests | PASS, 8/8 |
| Project and privacy static checks | PASS |
| AndroidManifest XML parse | PASS |
| No `INTERNET` permission | PASS |
| No `MANAGE_EXTERNAL_STORAGE` permission | PASS |
| Android Gradle compilation | PASS |
| Debug APK assembly | PASS |
| APK file presence and checksum | PASS |
| Emulator / physical-device installation | NOT RUN |
| SAF import, external share receive, MediaStore export on device | NOT RUN |
| Large-image memory and process-death recovery on device | NOT RUN |

## APK artifact

- Workflow artifact ID: `16738323440` (`image-batch-box-debug-apk`)
- APK file size: `24,945,698` bytes
- SHA-256: `2759197ca151bf50e4cbe9440e296970ccfcb4da21f216e1ac4f94bc7cf6af8e`
- Artifact retention: 30 days from 2026-12-14; download from the workflow run before expiry.

## Environment / acceptance boundary

The local execution container did not have the Android SDK or Gradle, so APK assembly was performed on the GitHub-hosted runner instead. The hosted compile and APK artifact were successful. No emulator or physical Android device was available in this workflow, so runtime/device acceptance remains open and is not claimed.

## Next acceptance work

- Install the APK on Android 10+ and validate SAF multi-select import and incoming `ACTION_SEND` / `ACTION_SEND_MULTIPLE`.
- Validate MediaStore output, format handling, EXIF privacy checks, manual redaction, and sharing of processed copies.
- Exercise low-memory large-image cases and application process death / resume behavior.
