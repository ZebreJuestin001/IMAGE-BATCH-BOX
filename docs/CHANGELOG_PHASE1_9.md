# IMAGE BATCH BOX V1.0.9 — Phase 1.9 changelog

Date: 2026-12-15

## Added — Print Layout Studio refinement

- Expanded standard paper presets: A4, A5, US Letter, 4×6 inch and 5×7 inch photo paper.
- Added validated custom paper dimensions from 50 to 500 mm per edge, including landscape layouts.
- Added an independent 1–20 copy count for every selected photo, with an apply-to-all default control.
- Added manual photo ordering controls; moving a photo also moves its independent copy count.
- Added a total placement guard of 300 before preview and PDF export.
- Updated the physical mm layout engine and PDF request model to consume each photo's own copy count and selected custom paper geometry.

## Validation

- Added 10 dependency-free Java tests for custom paper validation, standard paper dimensions, landscape paper and mixed per-photo copy counts.
- Expected core test total: 73.
- Android build, static checks and APK artifact status must be recorded from the Phase 1.9 CI run.
- Physical Android device and printer validation remain separate from CI.
