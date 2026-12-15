#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
python3 - <<'PY'
from pathlib import Path
import re
import xml.etree.ElementTree as ET
root = Path('.')
manifest = root / 'app/src/main/AndroidManifest.xml'
ET.parse(manifest)
xml = manifest.read_text()
for forbidden in ('android.permission.INTERNET', 'android.permission.MANAGE_EXTERNAL_STORAGE'):
    if forbidden in xml:
        raise SystemExit(f'FAIL: unexpected permission in manifest: {forbidden}')
required = [
    'app/src/main/java/com/imagebatchbox/app/MainActivity.kt',
    'app/src/main/java/com/imagebatchbox/app/processing/ImageProcessor.kt',
    'app/src/main/java/com/imagebatchbox/app/ui/ImageBatchViewModel.kt',
    'app/src/main/java/com/imagebatchbox/app/data/BatchSessionStore.kt',
    'core/src/main/java/com/imagebatchbox/core/Hashing.java',
    'core/src/main/java/com/imagebatchbox/core/TransformPolicy.java',
    'core/src/main/java/com/imagebatchbox/core/PixelMath.java',
    'app/src/main/java/com/imagebatchbox/app/processing/ImageTransform.kt',
    'app/src/main/java/com/imagebatchbox/app/processing/ImageEnhancement.kt',
    'app/src/main/java/com/imagebatchbox/app/processing/LongImageStitcher.kt',
    'app/src/main/java/com/imagebatchbox/app/processing/LongImageStitchDialog.kt',
    'core/src/main/java/com/imagebatchbox/core/StitchLayout.java',
    'core/src/main/java/com/imagebatchbox/core/GridSplitLayout.java',
    'app/src/main/java/com/imagebatchbox/app/processing/GridPhotoSplitEngine.kt',
    'app/src/main/java/com/imagebatchbox/app/processing/GridPhotoSplitDialog.kt',
    'core/src/main/java/com/imagebatchbox/core/IdPhotoSpec.java',
    'app/src/main/java/com/imagebatchbox/app/processing/IdPhotoStudioEngine.kt',
    'app/src/main/java/com/imagebatchbox/app/processing/IdPhotoStudioDialog.kt',
    'core/src/main/java/com/imagebatchbox/core/PrintLayoutSpec.java',
    'docs/CHANGELOG_PHASE1_9.md',
    'docs/CHANGELOG_PHASE1_10.md',
    'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutEngine.kt',
    'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt',
    'docs/CHANGELOG_PHASE1_7.md',
    'docs/CHANGELOG_PHASE1_8.md',
    '.github/workflows/android-build.yml',
]
missing = [name for name in required if not (root / name).is_file()]
if missing:
    raise SystemExit('FAIL: missing required project files: ' + ', '.join(missing))
app_gradle = (root / 'app/build.gradle.kts').read_text()
root_gradle = (root / 'build.gradle.kts').read_text()
wrapper_props = (root / 'gradle/wrapper/gradle-wrapper.properties').read_text()
checks = {
    'compileSdk 35': bool(re.search(r'compileSdk\s*=\s*35', app_gradle)),
    'minSdk 29 or newer': bool(re.search(r'minSdk\s*=\s*(2[9]|[3-9][0-9])', app_gradle)),
    'targetSdk 35': bool(re.search(r'targetSdk\s*=\s*35', app_gradle)),
    'versionCode 11': bool(re.search(r'versionCode\s*=\s*11', app_gradle)),
    'versionName 1.1.0-phase1.10': '1.1.0-phase1.10' in app_gradle,
    'activity-ktx declared explicitly': 'androidx.activity:activity-ktx:1.9.3' in app_gradle,
    'Android Gradle Plugin 8.7.3': '8.7.3' in root_gradle,
    'Gradle wrapper distribution 8.9': 'gradle-8.9-' in wrapper_props,
    'Locale import is present': 'import java.util.Locale' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'image transform UI is wired': 'ImageTransform' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'enhancement engine is wired into export': 'ImageEnhancementEngine.apply(' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/ImageProcessor.kt').read_text(),
    'watermark engine is wired into export': 'applyWatermark(context' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/ImageProcessor.kt').read_text(),
    'batch enhancement controls are present': '专业图像增强' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'long-image stitch engine uses bounded layout': 'StitchLayout.create(' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/LongImageStitcher.kt').read_text(),
    'long-image stitch UI is wired': 'LongImageStitchDialog(' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'grid split engine uses exact geometry': 'GridSplitLayout.create(' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/GridPhotoSplitEngine.kt').read_text(),
    'grid split UI is wired': 'GridPhotoSplitDialog(' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'grid split ZIP export is present': 'ZipOutputStream' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/GridPhotoSplitEngine.kt').read_text(),
    'ID photo physical-size geometry is used': 'IdPhotoSpec.toPixels(' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/IdPhotoStudioEngine.kt').read_text(),
    'ID photo crop geometry is used': 'IdPhotoSpec.crop(' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/IdPhotoStudioEngine.kt').read_text(),
    'ID photo dialog is wired': 'IdPhotoStudioDialog(' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'ID photo DPI is written and verified': 'JfifDpiOutputStream' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/IdPhotoStudioEngine.kt').read_text() and 'densityX != expectedDpi' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/IdPhotoStudioEngine.kt').read_text(),
    'ID photo multi-export ZIP is verified': 'verifyZip(resolver, zipUri, outputs.size)' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/IdPhotoStudioEngine.kt').read_text(),
    'print layout uses physical mm packing': 'PrintLayoutSpec.layout(' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutEngine.kt').read_text(),
    'print layout PDF export uses PdfDocument': 'PdfDocument()' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutEngine.kt').read_text(),
    'print layout verifies PDF page count': 'renderer.pageCount != expectedPages' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutEngine.kt').read_text(),
    'print layout cut marks are implemented': 'drawCutMarks(canvas' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutEngine.kt').read_text(),
    'print layout dialog is wired': 'PrintLayoutDialog(' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'PDF share action is wired': 'private fun sharePdf(' in (root / 'app/src/main/java/com/imagebatchbox/app/MainActivity.kt').read_text(),
    'print layout supports A5, Letter and 5x7 presets': all(token in (root / 'core/src/main/java/com/imagebatchbox/core/PrintLayoutSpec.java').read_text() for token in ['"a5"', '"letter"', '"photo_5x7"']),
    'custom paper dimensions are validated in core': 'customPaper(String label' in (root / 'core/src/main/java/com/imagebatchbox/core/PrintLayoutSpec.java').read_text(),
    'print export uses independent per-photo copy counts': 'request.photoCopies[index]' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutEngine.kt').read_text(),
    'print dialog supports per-photo copy controls': '此照片份数' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'print dialog supports manual photo ordering': 'movePhoto(index, index - 1)' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'print dialog supports custom paper dimensions': 'customWidthText' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'core validates manual page placements': 'manualLayout(Layout base' in (root / 'core/src/main/java/com/imagebatchbox/core/PrintLayoutSpec.java').read_text(),
    'manual editor supports drag gestures': 'detectDragGestures' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'manual editor exposes millimetre coordinates': 'X 坐标 mm' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text() and 'Y 坐标 mm' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'manual editor exposes per-photo rotation': '旋转 90°' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'manual editor exposes per-photo scaling': '单张照片缩放' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'manual layout edits are passed to PDF export': 'manualPlacements = activeManualPlacements' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutDialog.kt').read_text(),
    'PDF renderer rotates manual placements': 'canvas.rotate(rotation.toFloat()' in (root / 'app/src/main/java/com/imagebatchbox/app/processing/PrintLayoutEngine.kt').read_text(),

}
failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ': ' + name)
print('PASS: AndroidManifest.xml is well-formed')
print('PASS: no INTERNET or MANAGE_EXTERNAL_STORAGE permission declared')
print(f'PASS: {len(required)} required source/config files present' if not missing else 'FAIL: required files missing')
if failed:
    raise SystemExit('Static project checks failed: ' + ', '.join(failed))
PY
