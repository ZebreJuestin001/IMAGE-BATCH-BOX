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
- Core tests: **82/82 PASS**.
- Static checks: **42/42 PASS**; 26 required project files present.
- Android Kotlin/Compose Debug APK: **BUILD SUCCESSFUL**.
- GitHub Actions run 49545061885: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49545061885.
- APK SHA-256: b9214a3939c16d6131a2660762cd91f19dcbc287035d1d377969434b9e87a96d.
- Source ZIP SHA-256 is recorded in the delivered checksums manifest.
- Physical Android drag behaviour and real-printer calibration remain separate from CI.
