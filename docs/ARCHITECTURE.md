# Architecture Notes — Phase 1

## Processing sequence

1. Obtain image URI from SAF or Android share intent.
2. Read display name and dimensions; do not copy the whole gallery.
3. Persist one Room task row as `PENDING`, then `PROCESSING`.
4. Stream SHA-256 over the source URI.
5. Read EXIF orientation separately; decode a sampled bitmap to constrain memory.
6. Apply EXIF orientation, scale to the requested maximum dimension, then apply normalized manual redaction rectangles.
7. Encode to JPEG / PNG / WebP. If a target size is set, lower lossy quality and then reduce dimensions in bounded steps.
8. Create a unique MediaStore item under `Pictures/ImageBatchBox/Processed` using `IS_PENDING` while writing.
9. Re-open the exported item to verify that it is decodable; inspect privacy-related EXIF tags when the format parser supports it.
10. Mark the task `SUCCEEDED` or `FAILED`; one file's failure does not abort the remaining batch.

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
