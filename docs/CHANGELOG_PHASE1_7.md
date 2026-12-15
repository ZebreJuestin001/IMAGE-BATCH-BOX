# IMAGE BATCH BOX V1.0.7 — Phase 1.7 changelog

Date: 2026-12-15

## Added — IB-017 ID Photo & Background Studio

- Reference presets: China 1-inch / 2-inch, Japan passport / resume, US passport.
- Multi-preset export from one selected source image.
- Physical millimetre dimensions converted to exact target pixels at 300 or 600 DPI.
- Custom dimensions, bounded crop ratio, horizontal/vertical center adjustment and zoom.
- JFIF APP0 X/Y density metadata embedded into each JPEG and verified after writing.
- User-tapped background color sampling, crop-edge-connected flood fill, tolerance and feather controls, with white/light-blue/red replacement choices.
- Independent JPEG outputs and streamed ZIP archive.
- MediaStore pending writes, JPEG dimension/DPI verification, ZIP entry-count verification and rollback cleanup.
- No network or broad storage permission added; original image remains read-only.

## Safety and limitations

- Presets are common reference sizes, not a guarantee of acceptance by any authority.
- Background replacement is a simple color flood-fill, not AI/person segmentation. It can remove foreground pixels with colors similar to the sampled background; inspect outputs.
- Source is sampled to approximately 1.2 MP for memory safety; output can be upscaled, but this does not add detail.
- Source EXIF metadata is not copied.
- Face positioning, hair/complex-background segmentation and official photo-rule validation are not included.
- Device-level picker, MediaStore, DPI reader, ZIP and visual QA remain required.

## Tests

- 13 new dependency-free Java tests added; expected core total: 50.
- GitHub Actions run 49455408584: SUCCESS; 50/50 core tests, 23/23 static checks, 20 required files and Android Debug APK build passed.
- APK SHA-256: dc8c64f20eded95ef1d370ed32e43f0b85be9ba71cca9e328e1a13bb81b0a001.
- Physical-device picker, MediaStore, DPI reader, ZIP and visual QA remain NOT RUN.
