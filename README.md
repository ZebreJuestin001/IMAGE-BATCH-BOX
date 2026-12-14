# IMAGE BATCH BOX V1.0.2 — Phase 1.2

本仓库是 Android 本地图片批量处理箱的 Phase 1 源码项目。当前交付重点是可审查的 Kotlin/Compose 应用源码、可独立运行的 Java 核心模块和测试脚本。

## 1. 当前已实现

- Android 多图片导入：系统文件选择器 / SAF `OpenMultipleDocuments`。
- 接收其他应用通过 `ACTION_SEND` / `ACTION_SEND_MULTIPLE` 分享进来的图片。
- JPEG、PNG、WebP 输出。
- 批量最长边缩放、质量压缩、目标 KB 压缩（尽力达到，达不到时明确警告）。
- EXIF Orientation 方向纠正。
- 手动区域打码：拖动框选，输出时以不透明黑色像素扁平化。
- 图片重新编码为新文件，写入 `Pictures/ImageBatchBox/Processed`，不修改源文件。
- EXIF 隐私字段复查：GPS、设备型号、序列号、拍摄时间、软件、描述及用户注释等字段；无法确认时不报告“已清除”。
- SHA-256 流式精确重复检测；只标记，不自动删除。
- 批量文件名模板：`{name}`、`{index}`、`{date}`、`{width}`、`{height}`、`{format}`、`{hash8}`。
- Room 本地任务历史；单文件失败隔离，继续处理队列中的其他文件。
- 最近处理结果通过 Android 系统 Sharesheet 分享。
- 应用重启时，将上次遗留的 `PROCESSING` 任务标记为中断失败，保留已完成输出。

## 2. 当前未实现（明确留待后续阶段）

- 人脸、车牌、证件号、二维码、聊天头像昵称的自动识别：Phase 2 本地视觉/OCR模型。
- HEIC、AVIF、RAW、GIF 帧编辑、16-bit、ICC 专业色彩管理：后续格式引擎阶段。
- 相似图 pHash 分组：当前仅做 SHA-256 完全相同检测。
- 目录后台监听、自动分类、证件照规格库、背景抠图和替换：增强阶段。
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
│       ├── processing/          # Bitmap处理、EXIF、打码、MediaStore导出
│       └── ui/                  # ViewModel与UI状态
├── core/                        # 不依赖Android的Java核心逻辑
│   └── src/main/java/...        # 命名模板、SHA-256、任务状态机
├── docs/                        # 架构与测试报告
├── .github/workflows/           # GitHub-hosted Android build workflow
└── scripts/                     # 核心测试、静态检查与Android构建脚本
    ├── run_core_tests.sh        # 可独立运行的核心测试
    ├── check_project.sh         # 项目与隐私静态检查
    └── build_android.sh         # 本地APK构建入口
```

## 5. 构建环境

- Android Studio / Android Gradle Plugin 8.7.3
- Gradle 8.9
- JDK 17
- Android SDK Platform 35
- Android SDK Build Tools（由 Android Studio SDK Manager 安装）

在已安装 Android SDK 和 Gradle 的环境中：

```bash
# 在项目根目录
./scripts/run_core_tests.sh

# 首次使用时，如尚无 Gradle Wrapper，可在已安装 Gradle 8.9 的环境生成：
gradle wrapper --gradle-version 8.9

# 之后构建：
./gradlew :app:assembleDebug
```

APK 预期输出位置：

```text
app/build/outputs/apk/debug/app-debug.apk
```

也可以用 Android Studio 打开项目根目录，等待 Gradle Sync 完成后运行 `app` 配置。

## 6. Phase 1.2 构建与验证

- 应用版本：`1.0.2-phase1.2`，`versionCode 3`，`minSdk 29`，`targetSdk 35`，`compileSdk 35`。
- 修复主界面 `Locale` 缺失导入，并修正 Jetpack Compose `verticalScroll` 导入包；显式声明 `androidx.activity:activity-ktx`。
- GitHub Actions 构建已成功：[Run 49263438715](https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49263438715)。JDK 17、Android SDK 35、Gradle 8.9、核心测试、隐私静态检查、`:app:assembleDebug`、APK 校验及 artifact 上传全部通过。
- Debug APK 已生成，SHA-256：`2759197ca151bf50e4cbe9440e296970ccfcb4da21f216e1ac4f94bc7cf6af8e`。从上述 Actions run 下载 `image-batch-box-debug-apk` artifact，保留期为 30 天（自 2026-12-14 起）。
- 尚未执行模拟器或实体 Android 设备验收；SAF 导入、外部分享接收、MediaStore 输出、大图内存和进程死亡恢复仍需设备测试。
- 详细构建记录和边界见 `docs/PHASE1_2_BUILD_QA.md`。

## 7. Phase 1.2 测试结果

- Java 核心模块：`javac --release 11` 编译并运行 8 项自检，8/8 通过；GitHub Actions 重复运行通过。
- 项目与隐私静态检查：本地和 GitHub Actions 均通过；Manifest 不声明 `INTERNET` 或 `MANAGE_EXTERNAL_STORAGE`。
- Android Kotlin/Compose、Room、AtomicFile、MediaStore、ExifInterface：Android Debug APK 云端编译成功。
- APK：已生成并校验 SHA-256；尚未在模拟器或实体设备安装运行。Java 核心测试和 APK 编译成功不等于设备端功能验收。

## 8. Build locally

```bash
./scripts/run_core_tests.sh
./scripts/check_project.sh
./scripts/build_android.sh
```

For cloud builds, push this project to GitHub and run the `Android Build & QA` workflow. The resulting APK is uploaded as the `image-batch-box-debug-apk` workflow artifact.



