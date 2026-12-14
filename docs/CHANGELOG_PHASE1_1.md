# IMAGE BATCH BOX V1.0 Phase 1.1 — Change Log

Date: 2026-12-14

## Added
- Atomic local batch-session snapshot for queue, options, selection, redaction rectangles, per-image status and EXIF-checked output references.
- Explicit resume action after app restart; completed images are skipped.
- App-private staging for incoming share URIs that do not grant persistent read access.
- Disk-space preflight and partial-file cleanup for staged imports.
- Per-image status and failure message in the queue UI.

## Improved
- Bitmap decode longest-edge cap is now derived from app heap budget and capped at 2304 px.
- Redaction preview uses sampled decode and applies EXIF orientation before users draw redaction rectangles.
- Redaction writes in-place when the working bitmap is mutable.
- MediaStore pending item finalization is checked before returning success.
- EXIF verification checks an expanded list of privacy-related tags.

## Verified
- Dependency-free Java core tests: 8/8 passed.
- Session-store Kotlin source compiled against minimal API stubs to validate Kotlin syntax and the store's expected method signatures (not a full Android build).
- Android Gradle build and device tests were not run because this environment has no Gradle or Android SDK.

## Known limitations
- Resume is user-triggered when the app is reopened; it is not a promise of uninterrupted background execution after process death.
- The session snapshot and MediaStore output are not a single cross-store transaction. A force-stop in the narrow interval after output creation but before the success snapshot may create a duplicate output on retry.
- EXIF tag verification is not a formal guarantee that every vendor-specific metadata block, XMP payload or unknown container extension has been removed.
