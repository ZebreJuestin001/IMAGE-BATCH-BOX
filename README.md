# IMAGE BATCH BOX V1.1.0 — Phase 1.10

本仓库是 Android 本地图片批量处理箱的 Phase 1 源码项目。当前交付重点是可审查的 Kotlin/Compose 应用源码、可独立运行的 Java 核心模块和测试脚本。

## 1. 当前已实现

- Android 多图片导入：系统文件选择器 / SAF `OpenMultipleDocuments`。
- 接收其他应用通过 `ACTION_SEND` / `ACTION_SEND_MULTIPLE` 分享进来的图片。
- JPEG、PNG、WebP 输出。
- 批量最长边缩放、质量压缩、目标 KB 压缩（尽力达到，达不到时明确警告）。
- EXIF Orientation 方向纠正。
- 单张图片编辑：90°连续旋转、水平翻转、垂直翻转、拖动裁剪。
- 编辑器内的打码区域与裁剪区域会随旋转/翻转同步变换；设置保存在本地批次快照中。
- 手动区域打码：拖动框选，输出时以不透明黑色像素扁平化。
- 图片重新编码为新文件，写入 `Pictures/ImageBatchBox/Processed`，不修改源文件。
- EXIF 隐私字段复查：GPS、设备型号、序列号、拍摄时间、软件、描述及用户注释等字段；无法确认时不报告“已清除”。
- SHA-256 流式精确重复检测；只标记，不自动删除。
- 外部分享导入兼容 `EXTRA_STREAM`、`ClipData` 和 `Intent.data`，合并重复 URI。
- 批量图像增强：亮度、对比度、饱和度、色温、黑白/棕褐/复古/冷调/暖调滤镜、锐化和降噪。
- 水印：文字水印、透明 PNG 等图片水印、透明度与尺寸控制、平铺模式；水印资源通过用户选择的 URI 读取并保存在本地会话。
- 增强参数统一应用于所有选中图片；编辑器提供当前参数与水印的缩略预览，并支持参数撤销、重置和保存。
- 长图拼接工作站：2–30 张图片，支持纵向/横向拼接、顺序调整、间距与背景色设置，结果保存到独立 MediaStore 目录并可分享。
- 九宫格与图片分割工作站：单张图片支持 2×2、3×3、4×4 和自定义行列（每轴 2–10、总计最多 64 片），提供网格预览。
- 分割结果逐片导出为独立 PNG，并自动打包 ZIP；整数边界分配余数像素，保证所有切片无缝覆盖整个处理画面。
- 切片与 ZIP 使用 MediaStore pending-write，完成尺寸/ZIP 条目验证后统一发布；失败时清理未完成输出，原图只读。
- 超大源图按设备堆内存预算采样缩小后分割；PNG 编码无损，但超大图的处理像素尺寸可能低于原图尺寸。输出不保留源 EXIF 元数据。
- 证件照工作站：内置中国一寸/二寸、日本护照/履历书、美国护照等常见参考规格，支持多规格同时导出。
- 证件照按毫米和 DPI 计算目标像素尺寸，支持 300/600 DPI、自定义尺寸、自动比例裁剪、水平/垂直构图微调和缩放。
- JPEG 文件在 JFIF APP0 中写入 X/Y DPI，并在发布前重新读取校验图像像素尺寸与 DPI 元数据。
- 纯色背景替换：用户在预览中点击背景取样，使用边缘连通颜色泛洪与边缘柔化替换为白/浅蓝/红色；不宣称 AI 人像分割。
- 每个规格独立保存为 JPEG，逐个验证后打包 ZIP；所有 MediaStore 输出使用 pending-write，失败时回滚删除本轮输出。
- 超大源图按内存预算采样解码；处理图像像素上限约 120 万，目标输出单张最多 500 万像素。源 EXIF 不复制到证件照。
- 证件照打印排版工作站：A4 与 4×6 英寸相纸，自动按照片物理尺寸和混合规格进行分页排版。
- 读取 JPEG JFIF/EXIF DPI；无 DPI 元数据时明确按 300 DPI 估算，并提示用户可调整打印尺寸比例。
- 每张照片支持 1–20 份，支持 25%–150% 尺寸比例、2–15 mm 页面边距、1–8 mm 照片间距及裁切辅助线。
- Android PdfDocument 生成标准物理纸张尺寸 PDF；逐页复读校验页数和页面尺寸后发布到 Download/ImageBatchBox/PrintLayouts。
- PDF 输出使用 MediaStore pending-write；导出失败时删除未完成文件。原始照片只读，按需逐张解码、复用最近图片并释放位图。
- 纯 Java PrintLayoutSpec 实现确定性毫米级分页布局，最多 20 个源文件、每张照片 1–20 份、最多 300 个排版位置。
- Phase 1.9 增加 A5、US Letter、5×7 英寸纸张预设；自定义纸张每边支持 50–500 mm，可设置横向或纵向尺寸。
- Phase 1.9 支持每张照片独立设置份数，并提供批量默认份数应用。
- Phase 1.9 支持照片顺序手动上移/下移；照片顺序和各自份数同步移动。
- Phase 1.10 新增纸张画布拖拽排版、X/Y 毫米坐标编辑、单张 90°旋转和 50%–200% 独立缩放。
- 手动排版会逐项校验照片副本完整性、页面边距、比例、旋转角度和重叠；无效编辑不会进入 PDF。
- PDF 渲染器使用与预览相同的手动位置、旋转角度和物理尺寸；自动排版可一键恢复。
- 拼接时按 EXIF 方向校正，逐张采样解码；根据设备堆内存限制输出像素总量、宽度和最长边，避免同时加载全部原图。
- 批量文件名模板：`{name}`、`{index}`、`{date}`、`{width}`、`{height}`、`{format}`、`{hash8}`。
- Room 本地任务历史；单文件失败隔离，继续处理队列中的其他文件。
- 最近处理结果通过 Android 系统 Sharesheet 分享。
- 应用重启时，将上次遗留的 `PROCESSING` 任务标记为中断失败，保留已完成输出。

## 2. 当前未实现（明确留待后续阶段）

- 人脸、车牌、证件号、二维码、聊天头像昵称的自动识别：Phase 2 本地视觉/OCR模型。
- 自动透视纠偏、曲线/HSL、局部蒙版、专业色彩管理：后续增强阶段；当前提供基础全局色调与滤镜参数。
- HEIC、AVIF、RAW、GIF 帧编辑、16-bit、ICC 专业色彩管理：后续格式引擎阶段。
- 相似图 pHash 分组：当前仅做 SHA-256 完全相同检测。
- AI 人像分割、自动人脸定位/头顶留白/肩线检测与复杂背景抠图：后续 Phase 2 本地模型；当前背景替换仅为用户取样的边缘连通颜色替换。
- 后台无界持续执行：当前恢复机制在应用重新打开后由用户点击恢复，不承诺应用被系统结束后仍在后台自动运行；后续可在验证 WorkManager 后增加可控后台执行。
- 原子快照与 MediaStore 写入不是跨存储事务。若应用恰好在图片写出成功、快照尚未记录成功状态的极短窗口被强制终止，恢复时可能重复生成一张副本；原图不会受影响。
- 全局拦截其他应用分享：Android 普通应用不能保证拦截所有应用的外发分享。本项目仅接收系统分享意图，并提供本应用处理结果的分享入口；本阶段只复查已知 EXIF 字段，图像画面敏感信息仍需人工检查。

## 3. 隐私与数据边界

- Manifest 不声明 `INTERNET` 权限；图片处理路径不调用网络服务。
- 不申请 `MANAGE_EXTERNAL_STORAGE`；通过系统文件选择器获得用户授权的 URI。
- Room 任务数据库位于应用私有目录。
- 默认原图只读，输出写入 MediaStore 新项目。
- 手动打码为不可编辑的像素覆盖。请注意：原图仍然保留在用户原位置；需要对外发送时只能选择处理后的副本。
- 图片解码后重新编码会移除常见 EXIF/XMP/IPTC 附加信息，但 Android Bitmap 管线不承诺完整保留 ICC 配置文件、专业色彩元数据或所有 RAW 信息。若输出格式的 EXIF 解析器无法复查，本应用会将元数据清除状态标记为未确认，而不是宣称安全。
- 本阶段没有自动隐私识别模型；手动打码不能替代对整张图片的人工检查。

## 4. 项目结构

```text
ImageBatchBox/
├── app/                         # Android Kotlin + Jetpack Compose
│   └── src/main/java/com/imagebatchbox/app/
│       ├── MainActivity.kt      # 导入、参数、队列、手动打码、分享
│       ├── data/                # Room 任务记录
│       ├── processing/          # Bitmap处理、EXIF、打码、MediaStore导出、长图拼接、九宫格分割、证件照制作
│       └── ui/                  # ViewModel与UI状态
├── core/                        # 不依赖Android的Java核心逻辑
│   └── src/main/java/...        # 命名模板、SHA-256、任务状态机、拼接/网格/证件照物理尺寸与裁剪几何
├── docs/                        # 架构与测试报告
├── .github/workflows/           # GitHub-hosted Android build workflow
└── scripts/                     # 核心测试、静态检查与Android构建脚本
    ├── run_core_tests.sh        # 可独立运行的核心测试
    ├── check_project.sh         # 项目与隐私静态检查
    └── build_android.sh         # 本地APK构建入口
```

## 5. 构建环境

- Android Studio / Android Gradle Plugin 8.7.3
- Gradle 8.9（源码 ZIP 内含自动生成的 Gradle Wrapper）
- JDK 17
- Android SDK Platform 35
- Android SDK Build Tools（由 Android Studio SDK Manager 安装）

在已安装 Android SDK 和 Gradle 的环境中：

```bash
# 在项目根目录
./scripts/run_core_tests.sh

# 完整源码 ZIP 已包含 Gradle Wrapper：
./gradlew :app:assembleDebug
```

APK 预期输出位置：

```text
app/build/outputs/apk/debug/app-debug.apk
```

也可以用 Android Studio 打开项目根目录，等待 Gradle Sync 完成后运行 `app` 配置。

## 6. Phase 1.5–1.10 构建与验证

- 应用版本：`1.1.0-phase1.10`，`versionCode 11`，`minSdk 29`，`targetSdk 35`，`compileSdk 35`。
- 新增长图拼接工作站：支持 2–30 张图片、纵向/横向拼接、顺序调整、0–80px 间距及白/深灰/浅灰背景。
- 拼接引擎读取 EXIF 方向与源图尺寸，先计算统一宽度/高度布局，再根据设备堆大小限制输出像素预算和最长边。
- 图片逐张解码、校正方向并绘制到单一输出画布；不把全部原图同时载入内存。
- 输出使用 MediaStore `IS_PENDING` 写入 `Pictures/ImageBatchBox/Composed`，重新读取尺寸验证后才公开文件；失败时删除未完成项目。
- 拼接结果可通过 Android Sharesheet 分享；源图片不修改。
- Java 核心模块新增拼接布局几何测试；Phase 1.4 的色调、滤镜、水印与逐行锐化/降噪能力继续保留。
- 普通批处理导出顺序：EXIF方向纠正 → 用户旋转/翻转 → 色调/滤镜/锐化/降噪 → 水印 → 不透明打码 → 裁剪 → 限制最长边 → 编码 → MediaStore 新副本 → 可读性及 EXIF 字段复查。
- 新增全局亮度、对比度、饱和度、色温，黑白/棕褐/复古/冷调/暖调滤镜，锐化与降噪。
- 新增文字水印、图片水印、透明度/尺寸调节和平铺模式；用户选定的水印图片保存在应用私有目录或持久 URI 中。
- 全部增强参数作为批处理选项统一应用于所有选中图片，并随本地 AtomicFile 会话快照恢复。
- 单图编辑器显示当前批量增强与水印预览；参数面板支持撤销上一步、重置与显式保存。
- 图像增强采用逐行像素运算；锐化/降噪采用三行环形缓冲区，避免额外分配整图像素数组。
- 导出顺序：EXIF方向纠正 → 用户旋转/翻转 → 色调/滤镜/锐化/降噪 → 水印 → 不透明打码 → 裁剪 → 限制最长边 → 编码 → MediaStore 新副本 → 可读性及 EXIF 字段复查。
- GitHub Actions 执行 Java 核心测试、隐私静态检查和 Android Debug APK 构建；成功后上传 APK、SHA-256、完整源码 ZIP（含 Gradle Wrapper）和构建报告。
- Phase 1.6 CI / APK / 源码 ZIP 记录：[GitHub Actions run 49452109111](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49452109111)。
- 尚未执行实体 Android 设备验收；图片水印 URI 授权、第三方文件管理器分享、MediaStore、大图内存、PNG/ZIP 读取及滤镜视觉质量仍需真机验证。


### Phase 1.6 — Grid & Photo Split Studio

- 单张图片选择，提供 2×2、3×3、4×4 快捷预设及 2–10 行/列自定义网格；切片总数上限 64。
- 预览叠加网格线；用户可自定义输出文件名前缀。
- GridSplitLayout 使用整数边界计算每格位置，余数像素分配到末端单元，所有切片总面积严格等于处理图像面积。
- 逐片生成 PNG，不修改源图片；透明像素保留，PNG 编码无损。
- 超大图根据运行时堆预算使用 inSampleSize 降采样，避免全分辨率位图导致 OOM；结果界面显示实际处理尺寸。
- 切片写入 Pictures/ImageBatchBox/Split，ZIP 写入 Download/ImageBatchBox/Split；每个文件先以 IS_PENDING=1 写入。
- 重新读取每个 PNG 校验尺寸，并遍历 ZIP 条目验证数量后再发布全部输出；失败时删除本轮创建的文件。
- 可分别通过 Android Sharesheet 分享所有 PNG 或 ZIP；不申请网络或全盘存储权限。

### Phase 1.7 — ID Photo & Background Studio

- 规格库：25×35 mm、35×49 mm、35×45 mm、30×40 mm、51×51 mm；规格是常见参考值，正式提交前必须核对接收机构要求。
- 300/600 DPI 及 10–100 mm 自定义尺寸；核心几何限制输出最长边 4000px、总像素不超过 5MP。
- 自动按规格宽高比居中裁剪，允许用户调整水平/垂直构图位置和缩放。
- 背景替换由用户点击预览取样；仅对与取样颜色相近且连通裁剪边缘的像素进行泛洪替换，并提供容差/柔化参数。不是 AI 抠图，复杂背景需人工检查。
- JPEG 写入 JFIF APP0 X/Y DPI；保存后复读校验 JPEG 尺寸与 DPI，再将多规格文件打包 ZIP。
- 源图只读；图片与 ZIP 使用 MediaStore pending-write，校验完成后发布，失败清理本轮输出。
- 处理图像按设备预算采样，约 1.2MP；输出可能因源图采样而放大，细节不会因此增加。原始 EXIF 不复制到证件照。
- GitHub Actions Phase 1.8 run 49522378625：63/63 核心测试、29/29 静态检查、24 项必要文件和 Android Debug APK 构建全部成功。
- [Phase 1.8 功能构建记录](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49522378625)。
- [Phase 1.8 文档同步后的复核构建](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49523221686)。
- [Phase 1.7 CI 构建记录](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49455408584)。

### Phase 1.9 — Custom Paper & Per-photo Print Control

- 标准纸张扩展：A4、A5、US Letter、4×6 英寸和 5×7 英寸。
- 自定义纸张：宽高分别为 50–500 mm；支持横向和纵向尺寸。
- 每张照片单独设置 1–20 份；支持统一默认份数后再逐张微调。
- 照片列表提供上移/下移排序；重排时同步移动该照片的份数配置。
- 核心排版引擎继续使用物理毫米坐标、自动分页和 300 个排版位置上限。
- GitHub Actions run 49536115726：73/73 核心测试、35/35 静态检查、25 项必要文件和 Android Debug APK 构建全部成功。
- [Phase 1.9 CI 构建记录](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49536115726)。
- 真机打印机验收另行记录，CI 不代表物理打印测试通过。

## 7. 当前测试结果

- Java 核心模块：**82/82 通过**，新增手动毫米坐标、90°旋转、越界、重叠、副本完整性和缩放边界测试。
- 项目静态检查：**42/42 通过**；26 项必需源码/配置文件存在；Manifest 不声明 INTERNET 或 MANAGE_EXTERNAL_STORAGE。
- Android Kotlin/Compose Debug APK：GitHub Actions run 49545061885 构建成功；APK 约 25.6 MB，完整源码 ZIP 约 179 KB。
- APK SHA-256：`b9214a3939c16d6131a2660762cd91f19dcbc287035d1d377969434b9e87a96d`。
- 完整源码 ZIP 的 SHA-256 校验值记录在随版本交付的 `checksums.txt` 中。
- [Phase 1.10 CI 构建记录](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49545061885)。
- 真机拖拽体验、PDF 视觉效果、打印机实际纸张尺寸、硬件边距与 100% 比例验收仍未执行。
- APK 构建成功不等于真机功能验收；未执行的设备测试不标记为通过。

### Phase 1.8 — Print Layout Studio

- 支持 A4（210×297 mm）与 4×6 英寸（101.6×152.4 mm）两种纸张。
- 最多选择 20 张照片；读取像素尺寸、EXIF 方向、JFIF/EXIF DPI，并据此计算物理尺寸。
- 对没有 DPI 元数据的图片按 300 DPI 估算，界面明确标记来源；用户可用尺寸比例微调实际打印大小。
- 每张照片 1–20 份；支持 25%–150% 尺寸比例、2–15 mm 页边距、1–8 mm 图片间距。
- 自动混合规格排版、确定性分页、第一页布局预览与角部裁切辅助线。
- 使用 Android PdfDocument 输出 PDF，页面尺寸按毫米换算为 PDF points；用 PdfRenderer 校验页数和页面可读性。
- 输出目录：Download/ImageBatchBox/PrintLayouts；支持 Android Sharesheet 分享 PDF。
- 打印时选择实际大小/100%，关闭“适合页面”自动缩放。纸张驱动、打印机不可打印边距与实际纸张尺寸仍需现场验证。

### Phase 1.10 — Manual Print Layout Studio

- 在纸张画布上直接拖动照片，使用毫米坐标编辑精确定位。
- 单张照片支持 90°旋转和 50%–200% 等比例缩放。
- 多页预览与页码切换；支持恢复自动排版。
- 核心层校验每份照片恰好出现一次、纸张边距、缩放比例、旋转角度和照片之间无重叠。
- PDF 输出采用相同的手动坐标与旋转，不仅改变界面预览。
- 多选、布局模板持久化和跨页拖放留待后续增量。

## 8. 后续开发路线

- Phase 2：本地人像分割/人脸定位与自动构图，所有自动裁剪建议可人工调整。
- Phase 2：本地 OCR/视觉隐私辅助，覆盖人脸、车牌、证件号、二维码及截图文本；所有自动检测提供人工复核，不静默删除或自动发送。
- Phase 3：目录规则、自动分类、可控监听、处理队列恢复、预览与回滚。
- Phase 4：HEIC/AVIF/RAW/GIF、ICC/DPI/透明背景及更专业的色彩管理。
## 9. Build locally

```bash
./scripts/run_core_tests.sh
./scripts/check_project.sh
./scripts/build_android.sh
```

For cloud builds, push this project to GitHub and run the `Android Build & QA` workflow. The resulting APK is uploaded as the `image-batch-box-debug-apk` workflow artifact.



