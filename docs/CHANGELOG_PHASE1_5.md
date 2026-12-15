# IMAGE BATCH BOX V1.0.5 — Phase 1.5 changelog

Date: 2026-12-15

## Added — IB-015 Long Image Stitch Studio

- Import 2–30 images through Android SAF.
- Vertical or horizontal composition.
- Manual source ordering with move-up / move-down controls.
- Adjustable gap and solid white / dark gray / light gray background.
- EXIF orientation correction.
- Sequential sampled decoding; only one source bitmap is decoded at a time.
- Device-derived output pixel budget, cross-axis cap and maximum long-side guard.
- JPEG export to `Pictures/ImageBatchBox/Composed` using MediaStore pending-write semantics.
- Reopen-and-verify output dimensions before publishing; delete incomplete output on failure.
- Share the finished long image through Android Sharesheet.

## Safety and limitations

- Source files remain read-only.
- Output is JPEG; source EXIF metadata is not carried over.
- Large compositions are automatically downscaled to fit safe limits; impossible layouts are rejected.
- Android device picker, OEM MediaStore behavior, memory pressure and visual quality still require physical-device QA.

## Tests

- Dependency-free Java core suite: 27/27 passed locally.
- CI and APK result to be recorded after the workflow completes.
