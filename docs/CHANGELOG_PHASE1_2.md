# Phase 1.2 changelog

- Fixed the missing `java.util.Locale` import in `MainActivity.kt`.
- Added GitHub Actions Android build and QA workflow for hosted JDK 17 / Android SDK 35 / Gradle 8.9 builds.
- Added repository bootstrap extraction so the initial source archive can be expanded into a normal source tree by GitHub Actions.
- Added APK existence verification and SHA-256 checksum output to the build artifact.
- Updated Android version metadata to `versionCode 3`, `versionName 1.0.2-phase1.2`.
- Kept processing local-first; no `INTERNET` or `MANAGE_EXTERNAL_STORAGE` permission is introduced.

## Validation status

- Dependency-free Java core tests: run locally before upload; CI repeats them.
- Static project/privacy checks: run locally before upload; CI repeats them.
- Android APK compilation: must be reported only from the GitHub Actions run; not claimed as successful before that run completes.
