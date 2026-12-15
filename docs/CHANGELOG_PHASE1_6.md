# IMAGE BATCH BOX V1.0.6 — Phase 1.6 changelog

Date: 2026-12-15

## Added — IB-016 Grid & Photo Split Studio

- Single-image selection with a sampled preview and live grid overlay.
- 2×2, 3×3, 4×4 presets and custom 2–10 row/column grids, capped at 64 tiles.
- Exact integer geometry that distributes remainder pixels without gaps or overlaps.
- Independent PNG tiles with alpha preserved and filename prefix plus row/column numbering.
- Streaming ZIP export containing every tile.
- Memory-budgeted sampled decode for large inputs; processed dimensions are shown.
- EXIF orientation correction before grid layout.
- PNG and ZIP MediaStore pending writes, output verification and rollback cleanup.
- Separate Sharesheet actions for all PNG tiles and the ZIP archive.

## Safety and limitations

- Source images remain read-only; no Internet or broad storage permission is added.
- PNG encoding is lossless relative to the processed bitmap, but very large source images may be downsampled to fit the device heap budget.
- Source EXIF metadata is not copied to tiles.
- Real-device SAF, MediaStore, ZIP extraction, visual and memory-pressure QA remain necessary.

## Tests

- Dependency-free Java geometry tests expanded from 27 to 37 cases.
- GitHub Actions run 49452109111: SUCCESS; 37/37 core tests, 18 static checks and Android Debug APK build passed.
- APK assembly and complete source ZIP packaging passed; source archive includes Gradle Wrapper.
- Device-level SAF, MediaStore, ZIP extraction and visual QA remain NOT RUN.
