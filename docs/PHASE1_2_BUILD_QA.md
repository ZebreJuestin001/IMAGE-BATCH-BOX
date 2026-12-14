# IMAGE BATCH BOX V1.0 — Phase 1.2 Build & QA Report

Date: 2026-12-14

## Scope

- Review the Phase 1.1 Android source and build configuration.
- Fix source issues found during static review.
- Add a reproducible GitHub Actions Android build workflow.
- Add local project/privacy static checks and a deterministic build helper.
- Re-run the dependency-free core test suite.

## Source correction

- Added the missing `java.util.Locale` import used by the UI byte formatter in `MainActivity.kt`.

## Build automation added

- `.github/workflows/android-build.yml` provisions JDK 17, Android SDK Platform 35 / Build Tools 35.0.0, and Gradle 8.9 on GitHub-hosted Ubuntu.
- The workflow runs core tests and static project checks, assembles `:app:assembleDebug`, and uploads the debug APK as a workflow artifact.
- `scripts/check_project.sh` validates manifest XML, key project files, SDK/plugin/Gradle version alignment, and absence of `INTERNET` and `MANAGE_EXTERNAL_STORAGE` permissions.
- `scripts/build_android.sh` checks JDK, SDK Platform 35 and Gradle 8.9 before attempting a local APK build.

## Local checks executed in this environment

| Check | Result |
|---|---|
| Java core tests | PASS, 8/8 |
| Project/static privacy checks | PASS |
| AndroidManifest XML parse | PASS |
| Kotlin source parser smoke check | No syntax/structural diagnostics observed; full compile not possible without Android/Compose dependencies |
| Android Gradle Plugin build | NOT RUN |
| APK assembly | NOT RUN |
| Emulator/device installation | NOT RUN |

## Environment limitation

The execution environment has Java 21 and Kotlin compiler 1.9, but no Gradle executable, no Android SDK Platform 35, no Android Gradle Plugin cache, and no Gradle wrapper JAR. DNS/network access to the Gradle distribution host failed during this run. Consequently, this run did not produce or validate an APK.

The GitHub Actions workflow is included but has **not** been executed from this local environment. It becomes an actual Android build only after this project is pushed to a GitHub repository and the workflow is run successfully. Do not interpret workflow configuration as a completed build.

## Remaining acceptance work

- Obtain a successful GitHub Actions `:app:assembleDebug` run.
- Install the resulting APK on Android 10+ devices.
- Verify SAF import, incoming share intents, MediaStore output, EXIF removal, manual redaction, task restoration and large-image memory behavior on device.
- Run an emulator or physical-device test for process death and resume semantics.
