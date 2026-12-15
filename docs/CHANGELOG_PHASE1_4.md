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

- Dependency-free core tests: PASS, 20/20.
- Project/privacy static checks: PASS.
- Android Kotlin/Compose Debug APK: PASS in GitHub Actions.
- APK SHA-256: `be000a70248dcb496c3298d43cf8584b400be442af1ff37cdcea209c14121d12`.
- Source ZIP SHA-256: `fa2b078e39fc0fea8b13b0b63f68ec5825e11c7ec64e30c4059c55d5d3c38256`.
- Physical-device visual and URI-grant testing: not yet performed.
