# IMAGE BATCH BOX V1.0.3 — Phase 1.3 changelog

Date: 2026-12-14

## Added

- Per-image 90° rotation, horizontal flip and vertical flip controls.
- Drag-to-crop with normalized coordinates and a 5% minimum edge guard.
- Transform persistence in the atomic local batch snapshot; older snapshots without transform fields remain readable.
- Preview alignment: existing redaction and crop rectangles follow rotate/flip operations.
- Export pipeline applies EXIF orientation, user transforms, opaque redaction, crop, memory-bounded resize and format encoding in a deterministic order.
- External share intake now merges `EXTRA_STREAM`, `ClipData` and `Intent.data` URIs, then removes duplicates.
- Android-independent `TransformPolicy` plus four new geometry validation tests.
- GitHub Actions now uses read-only repository permissions, generates a Gradle Wrapper, builds via `./gradlew`, and uploads APK plus a complete source ZIP with checksum.

## Validation

- Dependency-free core tests: 12/12 passed.
- Project/privacy static checks: passed.
- Android Debug APK build: passed in GitHub Actions.
- Device/emulator runtime tests: not yet performed.
