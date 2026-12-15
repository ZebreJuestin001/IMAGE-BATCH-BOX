# IMAGE BATCH BOX V1.1.0 — Phase 1.10 changelog

Date: 2026-12-15

## Added — Manual Print Layout Studio

- Added manual placement records with page number, photo/copy identity, physical coordinates, bounding dimensions and right-angle rotation.
- Added core validation requiring all copies exactly once, page-margin compliance, 50–200% aspect-preserving scale, supported rotation angles and no overlaps.
- Added direct drag-and-drop on the paper preview; screen drag deltas are converted into physical millimetres.
- Added exact X/Y millimetre fields, per-photo 90-degree rotation and independent scale slider.
- Added multi-page navigation and one-tap restoration to the automatic layout.
- PDF export now consumes the manual layout and rotates each source bitmap around its physical placement centre.

## Validation

- Added 9 dependency-free Java tests for manual coordinates, rotation, bounds, overlap, missing/duplicate copies, invalid angles and scale limits.
- Expected core test total: 82.
- Android build, static checks and APK artifact status are pending the Phase 1.10 CI run.
- Physical Android drag behaviour and real-printer calibration remain separate from CI.
