# IMAGE BATCH BOX V1.0.4 — Phase 1.4 changelog

Date: 2026-12-15

## Added

- Global brightness, contrast, saturation and temperature adjustments.
- Grayscale, sepia, vintage, cool and warm filters.
- Bounded row-buffer sharpening and denoising.
- Text watermark and user-selected image watermark.
- Watermark opacity, scale and tiled placement.
- Batch-wide enhancement settings applied to all selected images.
- Atomic snapshot persistence for enhancement and watermark options.
- Single-image editor preview uses the same tone/filter/watermark pipeline on a sampled image.
- Batch parameter undo, reset and explicit save controls.
- Android-independent PixelMath operations and additional JVM tests.

## Processing and privacy order

EXIF orientation → rotate/flip → tone/filter/sharpen/denoise → watermark → opaque redaction → crop → resize → encode.

Redaction remains after watermark compositing so a watermark cannot obscure a privacy mask. Source images are read-only; exported files are new MediaStore items.

## Validation

- Dependency-free core tests: 20/20 expected after CI execution.
- Static project/privacy checks: run by GitHub Actions.
- Android Debug APK: run by GitHub Actions.
- Physical-device visual and URI-grant testing: not yet performed.
