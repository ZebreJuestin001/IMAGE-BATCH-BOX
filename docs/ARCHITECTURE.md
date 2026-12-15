# Architecture Notes — Phase 1

## Processing sequence

1. Obtain image URI from SAF or Android share intent.
2. Read display name and dimensions; do not copy the whole gallery.
3. Persist one Room task row as `PENDING`, then `PROCESSING`.
4. Stream SHA-256 over the source URI.
5. Read EXIF orientation separately; decode a sampled bitmap to constrain memory.
6. Apply EXIF orientation, then the user's per-image quarter-turn rotation and horizontal/vertical flips.
7. Apply global tone adjustments and filter, then bounded row-buffer sharpening/denoising.
8. Apply optional text/image watermark; watermark images are sampled to a bounded maximum edge before compositing.
9. Apply normalized opaque redaction rectangles in the editor's transformed coordinate space so privacy masks cover any watermark.
10. Apply the normalized crop rectangle after redaction, then constrain the longest edge to the memory budget.
11. Encode to JPEG / PNG / WebP. If a target size is set, lower lossy quality and then reduce dimensions in bounded steps.
12. Create a unique MediaStore item under `Pictures/ImageBatchBox/Processed` using `IS_PENDING` while writing.
13. Re-open the exported item to verify that it is decodable; inspect privacy-related EXIF tags when the format parser supports it.
14. Mark the task `SUCCEEDED` or `FAILED`; one file's failure does not abort the remaining batch.

## Memory policy

- Sequential processing; no whole-batch bitmap retention.
- Decode bounds first and use `inSampleSize` before pixel allocation.
- Maximum requested dimension is clamped to 320–4096 px, then reduced by the heap-based budget to a maximum effective edge of 2304 px.
- Temporary bitmaps are recycled when replaced or after output.
- Encoded bytes are held for one image at a time.

## Data policy

- No Internet permission is declared.
- SAF grants the app access only to user-selected items.
- Original URI is never opened for write.
- Output is a new MediaStore item.
- Room stores URI strings, file names, status, hashes, output URI, error/warning and timestamps; it does not store OCR text or image pixels.

## Safety boundaries

- Manual redaction is a solid opaque black pixel fill, not a removable layer.
- Automatic detection is not implemented in Phase 1.
- EXIF re-encoding is not a substitute for a full forensic metadata scrubber; if the verification parser cannot confirm removal, the result is marked unconfirmed.
- No system-wide outgoing-share interception is claimed.


## Phase 1.1 稳定性补强

- `BatchSessionStore` 使用 Android `AtomicFile` 保存 JSON 快照，避免普通文件覆盖时发生半写入。快照只保存 URI、文件元信息、处理参数、打码矩形、状态和 EXIF 字段复查通过的输出 URI，不保存图片像素或 OCR 文本。
- 无法获得持久化 URI 读取授权时，将用户明确选择的源图暂存到应用私有 `files/imports`；SAF 已持久授权的 URI 保留引用。原始来源文件不修改。
- 每张图片开始处理前保存 `PROCESSING`，完成后保存 `SUCCEEDED` 或 `FAILED`。启动恢复时将残留 `PROCESSING` 规范化为 `FAILED`，用户可主动恢复未完成项，成功项跳过。
- 图片解码根据 `Runtime.maxMemory()` 计算保守最长边上限（最长边最多 2304px）；预览先读取 bounds，再采样解码并按 EXIF 方向纠正。手动打码在可变工作位图上原位绘制，避免无必要的全尺寸复制。
- 恢复快照与 MediaStore 输出不构成跨系统事务。若进程恰好在输出写入完成、状态快照落盘之前被强制结束，可能出现重复输出副本；源文件不会被覆盖。


## Phase 1.3 geometry editing

- `ImageTransform` stores quarter-turn rotation, horizontal/vertical flips and an optional normalized crop.
- `TransformPolicy` is Android-independent and validates supported rotation values and crop bounds; its guards are exercised by dependency-free core tests.
- Per-image transforms are stored in the existing AtomicFile session snapshot. Missing transform fields in older version-1 snapshots default to identity, preserving backward compatibility.
- The editor preview applies the same transform order as export. Existing redaction and crop rectangles are mapped when a rotate/flip action is selected so they continue to cover the same visual content.
- Redaction is applied before crop; this preserves the coordinate space used by the editor and avoids accidentally shifting privacy masks.


## Phase 1.4 enhancement pipeline

- `ImageEnhancement` contains bounded integer controls for brightness, contrast, saturation, temperature, filter, sharpen and denoise.
- `PixelMath` is Android-independent; channel transforms are deterministic and covered by dependency-free tests.
- `ImageEnhancementEngine` processes tone adjustments one scanline at a time. Sharpening and denoising use a three-row ring buffer, avoiding a full-size intermediate pixel array.
- `WatermarkOptions` supports text and a user-selected image URI, opacity, scale and tiled placement. Watermark overlays are decoded to a maximum 640px edge.
- Batch enhancement options are global for selected images and serialized in the existing AtomicFile snapshot. A selected watermark URI is persisted or staged in app-private storage before use.
- Editor preview runs the same enhancement and watermark pipeline on a sampled image. It is a visual preview, not a pixel-identical guarantee for the final full-resolution encode.
- Export order places opaque redaction after watermark compositing so a watermark cannot cover a privacy mask.


## Phase 1.5 — Long image stitching

- The UI accepts 2–30 SAF image URIs and allows explicit ordering, vertical/horizontal direction, spacing and a solid background.
- Source bounds and EXIF orientation are read before allocation. The Android-independent `StitchLayout` computes aligned destination rectangles while respecting a device-derived pixel budget, a cross-axis cap and a maximum long side.
- `LongImageStitcher` allocates one output bitmap and decodes each source sequentially with `inSampleSize`; each source is orientation-corrected, drawn, and recycled before the next is decoded.
- Output is a new JPEG MediaStore item under `Pictures/ImageBatchBox/Composed`. It is written with `IS_PENDING=1`, reopened to verify dimensions, then published. A failed write is deleted.
- The source images are never modified. The output is JPEG and does not preserve source EXIF metadata. If the output would exceed safe dimensions or memory, the engine rejects it with an actionable error rather than attempting an unbounded allocation.


## Phase 1.6 — Grid & Photo Split Studio

- The user selects one image through SAF. The picker grant is persisted when the provider supports it; otherwise the temporary grant is used for the active session.
- GridSplitLayout is Android-independent. It validates 2–10 rows and columns, caps the total at 64 tiles, and computes row-major integer boundaries using long multiplication. The sum of tile areas equals the processed bitmap area, including non-divisible width/height remainders.
- The preview decodes a sampled, EXIF-oriented bitmap on an IO dispatcher and draws the requested grid overlay. Preview bitmaps are recycled when replaced or when the dialog leaves composition.
- The export engine reads bounds and EXIF orientation, chooses a power-of-two inSampleSize using the runtime heap budget and maximum edge, then processes one tile bitmap at a time.
- Tiles are independent PNG files in Pictures/ImageBatchBox/Split; PNG preserves alpha and is lossless relative to the processed bitmap. Very large inputs may be downsampled before splitting; the UI reports the actual processed dimensions. Source EXIF metadata is not carried into tiles.
- A ZIP is streamed from the pending tile URIs to Download/ImageBatchBox/Split. Each PNG is reopened to verify its dimensions; the ZIP is reopened and its non-directory entry count is checked.
- All tile and ZIP entries remain IS_PENDING=1 until verification completes. They are then published; if any step fails, all URIs created by that run are deleted. Original source URIs are never opened for write.
- PNG and ZIP sharing use Android Sharesheet with URI read grants. No network or broad storage permission is introduced.


## Phase 1.7 — ID Photo & Background Studio

- The UI selects one SAF image, previews an EXIF-oriented sample and offers five reference presets: 25×35, 35×49, 35×45, 30×40 and 51×51 mm. These are reference dimensions, not a guarantee of acceptance by a government or issuing authority.
- IdPhotoSpec is Android-independent. It converts physical millimetres to integer pixels at the selected DPI, clamps output to 4,000 px per edge and 5 MP total, and computes normalized aspect-ratio crop geometry with bounded center and zoom controls.
- The engine decodes one sampled source bitmap (up to approximately 1.2 MP / 1,600 px edge), corrects EXIF orientation, crops per selected target ratio and resizes one variant at a time.
- Optional background replacement is explicitly a color flood-fill, not semantic segmentation. The user taps a background sample in the preview; for each crop, the engine flood-fills only similar-colored pixels connected to the crop boundary and applies a feather band. Complex/gradient backgrounds and foreground colors similar to the sampled background require manual review.
- JPEG output includes a JFIF APP0 density segment with units set to dots-per-inch and equal X/Y density. The engine reopens every JPEG to verify pixel dimensions and the density header before adding it to the ZIP.
- Every image and ZIP is first written with IS_PENDING=1. The ZIP is streamed from the completed JPEG URIs, its entry count is checked, and outputs are published only after validation. Any failure deletes every URI created by that run.
- Output images are saved under Pictures/ImageBatchBox/IDPhoto; the archive is saved under Download/ImageBatchBox/IDPhoto. The original image is read-only and source EXIF metadata is not copied.
- Custom output is limited to 10–100 mm, 72–1,200 DPI in core validation, 4,000 px maximum edge and 5 MP total; the UI exposes 300 and 600 DPI. A sampled source may be upscaled to meet print dimensions, but upscaling does not create missing detail.
- This feature does not provide face detection, automatic head/shoulder positioning, AI segmentation or regulatory compliance validation.


## Phase 1.8 — Print Layout Studio

- The Android SAF picker selects up to 20 source images. Inspection reads bounds, EXIF orientation and JFIF/EXIF density. Images without usable density metadata are explicitly estimated at 300 DPI; the UI exposes a print-size scale control rather than silently claiming a measured physical size.
- Physical width and height are calculated as pixels × 25.4 / DPI after applying the EXIF orientation's axis swap. Mixed source sizes remain independent.
- The pure-Java PrintLayoutSpec performs deterministic shelf packing in millimetres for A4 (210×297 mm) and 4×6 inch (101.6×152.4 mm) paper. It validates photo dimensions, margins, gaps, copy count, photo count and a 300-placement ceiling; overflow creates additional pages.
- The Compose preview renders the first page and reports total pages and placements. The UI exposes 1–20 copies per selected photo, 25%–150% physical size scaling, 2–15 mm margins, 1–8 mm gaps and optional corner cut marks.
- The Android engine creates each PDF page using PdfDocument. Physical mm coordinates are converted to points (72 points per inch); bitmap images are decoded on demand, EXIF-oriented and released after their last adjacent copy to bound memory.
- The output is created under Download/ImageBatchBox/PrintLayouts with MediaStore IS_PENDING=1. PdfRenderer reopens the completed file and verifies the page count and readable page dimensions before the item is published. Failure deletes the pending PDF.
- PDF sharing uses ACTION_SEND with application/pdf and a ClipData read grant. The original photos remain read-only. Print dialogs must use actual size/100% with fit-to-page scaling disabled.
- Limitations: PDF page dimensions are rounded to whole points by Android PdfDocument; printer hardware margins, paper feed and physical output size require real-device/printer QA. No image rotation is applied by the packer; oversized images require reducing the print-size scale.


## Phase 1.9 — Custom Paper & Per-photo Print Control

- The paper catalogue now includes A4, A5, US Letter, 4×6 inch and 5×7 inch stock. User-defined paper sizes are constructed through a validated core factory and restricted to 50–500 mm per edge.
- Custom width and height can be entered independently, so landscape and portrait page orientations are supported without changing the packing algorithm.
- PrintLayoutRequest now carries a copy-count list aligned with the selected photo list. Each photo is validated independently at 1–20 copies; the total is capped at 300 placements before layout or PDF rendering.
- The Compose UI offers a default copy count that can be applied to all selected photos, followed by per-photo overrides.
- Manual up/down ordering changes the photo list and its copy-count list in one state update to prevent a mismatch between image and quantity.
- PDF page size and placement coordinates continue to use the same physical-mm layout engine; PDF output is generated through the Phase 1.8 PdfDocument path.


## Phase 1.10 — Manual Print Layout Studio

- `PrintLayoutSpec.ManualPlacement` stores a one-based page number, source photo/copy identity, physical X/Y, rotated bounding-box width/height and a right-angle rotation.
- `manualLayout` requires every auto-generated copy exactly once, rejects unknown/duplicate/missing copies, unsupported rotation, aspect-ratio distortion, scale outside 50–200%, margin overflow and same-page rectangle overlap.
- The Compose editor starts from the deterministic auto layout. Canvas drag deltas are converted back to millimetres; every proposed edit is validated before becoming state. Coordinate entry, 90-degree rotation and individual scale use the same validator.
- Manual page edits are passed in `PrintLayoutRequest`; the export engine reconstructs a validated `Layout` before rendering.
- PDF rendering rotates the source bitmap around each placement centre while retaining the requested physical bounding box. Cut marks are drawn around the rotated box.
- The automatic layout remains the reset point. Multi-select, persisted templates and cross-page drag-and-drop are not included in this phase.
