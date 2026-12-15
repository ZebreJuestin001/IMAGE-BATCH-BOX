# IMAGE BATCH BOX V1.0.8 — Phase 1.8 changelog

Date: 2026-12-15

## Added — IB-018 Print Layout Studio

- A4 and 4×6 inch physical paper presets.
- Multi-image SAF selection, up to 20 source photos.
- JFIF/EXIF DPI inspection; explicit 300 DPI fallback for files without density metadata.
- Mixed physical photo sizes and deterministic mm-based shelf packing.
- 1–20 copies per source photo; automatic multi-page overflow.
- Print-size scaling, page margins, image gaps and optional corner cut marks.
- First-page preview and page/copy totals.
- Android PdfDocument PDF output with physical page dimensions in points.
- PdfRenderer re-open verification of PDF page count and page readability.
- MediaStore pending-write, rollback on failure and PDF Sharesheet support.
- On-demand EXIF-oriented bitmap decode and recycling to limit memory use.

## Limitations and QA

- The packer does not rotate individual photos; oversized items require reducing the print-size scale.
- PDF page dimensions are rounded to whole PDF points by Android PdfDocument.
- Printer hardware margins, actual paper feed and 100% scale require physical printer verification.
- Source files without DPI metadata are estimated at 300 DPI; user-visible warning is shown.
- Real-device PDF render, memory and printer QA are not marked passed without a device.

## Tests

- 13 new dependency-free Java geometry tests; total: 63/63 PASS.
- GitHub Actions run 49522378625: SUCCESS; 29/29 static checks, 24 required files and Android Debug APK build passed.
- APK SHA-256: 05a290988eaba0e40c17b9e75d89c6d0a46c9da26ffa54a93b9adaab05bff7e6.
- Physical-device PDF generation and printer QA remain NOT RUN.
