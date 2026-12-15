package com.imagebatchbox.app.processing

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.imagebatchbox.core.IdPhotoSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt
import java.util.Locale

@Composable
fun IdPhotoStudioDialog(
    uri: Uri?,
    onPick: () -> Unit,
    onDismiss: () -> Unit,
    onExport: suspend (IdPhotoExportRequest) -> IdPhotoBatchResult,
    onShareImages: (List<Uri>) -> Unit,
    onShareZip: (Uri) -> Unit
) {
    val context = LocalContext.current
    val presets = remember { IdPhotoSpec.presets() }
    var selectedIds by remember { mutableStateOf(setOf("jp_passport")) }
    var customEnabled by remember { mutableStateOf(false) }
    var customWidthText by remember { mutableStateOf("35") }
    var customHeightText by remember { mutableStateOf("45") }
    var dpi by remember { mutableStateOf(300) }
    var centerX by remember { mutableStateOf(0.5f) }
    var centerY by remember { mutableStateOf(0.5f) }
    var zoom by remember { mutableStateOf(1f) }
    var replaceBackground by remember { mutableStateOf(false) }
    var sampledColor by remember { mutableStateOf<Int?>(null) }
    var replacementColor by remember { mutableStateOf(AndroidColor.WHITE) }
    var tolerance by remember { mutableStateOf(36f) }
    var feather by remember { mutableStateOf(12f) }
    var baseName by remember { mutableStateOf("ID_Photo") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<IdPhotoBatchResult?>(null) }
    LaunchedEffect(uri) {
        sampledColor = null
        replaceBackground = false
        result = null
        status = ""
    }
    val preview by produceState<Bitmap?>(initialValue = null, uri) {
        value = uri?.let { selected ->
            withContext(Dispatchers.IO) { IdPhotoStudioEngine.loadPreview(context, selected) }
        }
    }
    DisposableEffect(preview) {
        onDispose { preview?.takeIf { !it.isRecycled }?.recycle() }
    }
    val scope = rememberCoroutineScope()

    val variants = buildList {
        presets.filter { it.id in selectedIds }.forEach { preset ->
            add(IdPhotoVariant(preset.id, preset.label, preset.widthMm, preset.heightMm))
        }
        if (customEnabled) {
            val width = customWidthText.toDoubleOrNull()
            val height = customHeightText.toDoubleOrNull()
            if (width != null && height != null) {
                add(IdPhotoVariant("custom", "自定义", width, height))
            }
        }
    }
    val variantSizes = variants.mapNotNull { variant ->
        try {
            val size = IdPhotoSpec.toPixels(variant.widthMm, variant.heightMm, dpi)
            "${variant.label}：${size.width} × ${size.height}px"
        } catch (_: Exception) {
            null
        }
    }
    val validVariants = variants.isNotEmpty() && variants.size <= 6 &&
        variantSizes.size == variants.size
    val backgroundReady = !replaceBackground || sampledColor != null
    val previewVariant = variants.firstOrNull()
        ?: IdPhotoVariant("preview", "预览", 35.0, 45.0)
    val previewCrop = preview?.let { bitmap ->
        try {
            IdPhotoSpec.crop(
                bitmap.width,
                bitmap.height,
                previewVariant.widthMm / previewVariant.heightMm,
                centerX.toDouble(),
                centerY.toDouble(),
                zoom.toDouble()
            )
        } catch (_: Exception) {
            null
        }
    }
    val imageBitmap = preview?.takeIf { !it.isRecycled }?.asImageBitmap()

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().heightIn(max = 720.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("证件照与背景工作站", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "本地制作 · 多规格导出 · JPEG 内嵌打印 DPI",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "尺寸为常见参考规格；各国/机构要求可能不同，提交前请核对官方照片规范。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.error
                )
                if (uri == null) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "请选择一张清晰、正面、光线均匀的原始照片。",
                            modifier = Modifier.padding(14.dp),
                            fontSize = 12.sp
                        )
                    }
                    Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
                        Text("选择照片")
                    }
                } else {
                    Text(
                        uri.lastPathSegment?.substringAfterLast('/')?.takeLast(54) ?: "已选择照片",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (preview != null && imageBitmap != null && previewCrop != null) {
                        Canvas(
                            modifier = Modifier.fillMaxWidth().height(230.dp)
                                .pointerInput(preview, previewCrop) {
                                    detectTapGestures { tap ->
                                        val bitmap = preview ?: return@detectTapGestures
                                        val scale = min(
                                            size.width / bitmap.width.toFloat(),
                                            size.height / bitmap.height.toFloat()
                                        )
                                        val drawWidth = bitmap.width * scale
                                        val drawHeight = bitmap.height * scale
                                        val drawLeft = (size.width - drawWidth) / 2f
                                        val drawTop = (size.height - drawHeight) / 2f
                                        if (tap.x in drawLeft..(drawLeft + drawWidth) &&
                                            tap.y in drawTop..(drawTop + drawHeight)) {
                                            val x = (((tap.x - drawLeft) / drawWidth) * bitmap.width)
                                                .toInt().coerceIn(0, bitmap.width - 1)
                                            val y = (((tap.y - drawTop) / drawHeight) * bitmap.height)
                                                .toInt().coerceIn(0, bitmap.height - 1)
                                            sampledColor = bitmap.getPixel(x, y)
                                            replaceBackground = true
                                            result = null
                                            status = ""
                                        }
                                    }
                                }
                        ) {
                            val bitmap = imageBitmap
                            val scale = min(
                                size.width / bitmap.width.toFloat(),
                                size.height / bitmap.height.toFloat()
                            )
                            val drawWidth = bitmap.width * scale
                            val drawHeight = bitmap.height * scale
                            val drawLeft = (size.width - drawWidth) / 2f
                            val drawTop = (size.height - drawHeight) / 2f
                            drawImage(
                                bitmap,
                                dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                                dstSize = IntSize(drawWidth.roundToInt(), drawHeight.roundToInt())
                            )
                            val crop = previewCrop
                            val left = drawLeft + crop.left.toFloat() * drawWidth
                            val top = drawTop + crop.top.toFloat() * drawHeight
                            val right = drawLeft + crop.right.toFloat() * drawWidth
                            val bottom = drawTop + crop.bottom.toFloat() * drawHeight
                            val shade = Color.Black.copy(alpha = 0.42f)
                            drawRect(shade, Offset(drawLeft, drawTop), Size(drawWidth, top - drawTop))
                            drawRect(shade, Offset(drawLeft, bottom), Size(drawWidth, drawTop + drawHeight - bottom))
                            drawRect(shade, Offset(drawLeft, top), Size(left - drawLeft, bottom - top))
                            drawRect(shade, Offset(right, top), Size(drawLeft + drawWidth - right, bottom - top))
                            drawRect(
                                Color(0xff25d366),
                                Offset(left, top),
                                Size(right - left, bottom - top),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                        Text(
                            "绿色框为裁剪范围。拖动下方位置和缩放参数调整构图。",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text("预览解码失败；请尝试 JPEG 或 PNG 图片。", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onPick, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                        Text("更换照片")
                    }

                    Text("规格库（可多选）", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    presets.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { preset ->
                                FilterChip(
                                    selected = preset.id in selectedIds,
                                    onClick = {
                                        selectedIds = if (preset.id in selectedIds) {
                                            selectedIds - preset.id
                                        } else {
                                            selectedIds + preset.id
                                        }
                                        result = null
                                        status = ""
                                    },
                                    label = {
                                        Text(
                                            "${preset.label} ${preset.widthMm.toInt()}×${preset.heightMm.toInt()}",
                                            fontSize = 10.sp
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = customEnabled,
                            onCheckedChange = {
                                customEnabled = it
                                result = null
                                status = ""
                            }
                        )
                        Text("加入自定义尺寸", fontSize = 12.sp)
                    }
                    if (customEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customWidthText,
                                onValueChange = { customWidthText = it.take(5); result = null; status = "" },
                                label = { Text("宽 mm") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = customHeightText,
                                onValueChange = { customHeightText = it.take(5); result = null; status = "" },
                                label = { Text("高 mm") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text("打印分辨率", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = dpi == 300, onClick = { dpi = 300; result = null },
                            label = { Text("300 DPI") })
                        FilterChip(selected = dpi == 600, onClick = { dpi = 600; result = null },
                            label = { Text("600 DPI") })
                    }
                    variantSizes.forEach { Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (!validVariants) {
                        Text(
                            "至少选择一个规格；自定义尺寸需为 10–100 mm，输出不超过 500 万像素。",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp
                        )
                    }

                    Text("构图微调", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    SliderRow("水平位置", centerX, 0f..1f) { centerX = it; result = null }
                    SliderRow("垂直位置", centerY, 0f..1f) { centerY = it; result = null }
                    SliderRow("放大", zoom, 1f..3f) { zoom = it; result = null }

                    Card {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = replaceBackground,
                                    onCheckedChange = {
                                        replaceBackground = it
                                        result = null
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text("替换纯色背景", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Text(
                                        if (sampledColor == null) "点击上方照片中的背景区域取样"
                                        else "已取样颜色：#${String.format(Locale.ROOT, "%06X", sampledColor!! and 0xffffff)}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (replaceBackground) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        "白色" to AndroidColor.WHITE,
                                        "浅蓝" to AndroidColor.rgb(67, 142, 219),
                                        "红色" to AndroidColor.rgb(220, 35, 45)
                                    ).forEach { (label, color) ->
                                        FilterChip(
                                            selected = replacementColor == color,
                                            onClick = { replacementColor = color; result = null },
                                            label = { Text(label, fontSize = 11.sp) }
                                        )
                                    }
                                }
                                SliderRow("颜色容差", tolerance, 8f..140f) { tolerance = it; result = null }
                                SliderRow("边缘柔化", feather, 0f..50f) { feather = it; result = null }
                                Text(
                                    "仅替换与取样颜色相近、且连通照片边缘的背景像素。适合纯色或近似纯色背景；不是 AI 人像抠图，复杂背景和与背景同色的头发/衣物可能误删，请检查预览与成品。",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = baseName,
                        onValueChange = { baseName = it.take(48); result = null },
                        label = { Text("文件名前缀") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (busy) {
                        Text("正在逐个生成证件照、写入 DPI 并验证 ZIP…", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    if (status.isNotBlank()) {
                        Text(status, fontSize = 11.sp,
                            color = if (result == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                    result?.let { saved ->
                        Text(
                            "完成：${saved.outputs.size} 个规格 · ${if (saved.backgroundReplaced) "已替换背景" else "保留原背景"}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Text(
                            "照片：Pictures/ImageBatchBox/IDPhoto\n压缩包：Download/ImageBatchBox/IDPhoto · ${formatZipBytes(saved.zipBytes)}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        saved.outputs.forEach { output ->
                            Text(
                                "${output.label} · ${output.width}×${output.height}px · ${output.dpi} DPI",
                                fontSize = 10.sp
                            )
                        }
                        OutlinedButton(onClick = { onShareImages(saved.outputs.map { it.uri }) },
                            modifier = Modifier.fillMaxWidth()) { Text("分享全部证件照") }
                        OutlinedButton(onClick = { onShareZip(saved.zipUri) },
                            modifier = Modifier.fillMaxWidth()) { Text("分享 ZIP 压缩包") }
                    }
                    if (replaceBackground && sampledColor == null) {
                        Text("已开启背景替换，请先点击照片中的背景区域取样。", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                    Button(
                        onClick = {
                            if (validVariants) {
                                scope.launch {
                                    busy = true
                                    result = null
                                    status = ""
                                    try {
                                        val request = IdPhotoExportRequest(
                                            variants = variants,
                                            dpi = dpi,
                                            centerX = centerX.toDouble(),
                                            centerY = centerY.toDouble(),
                                            zoom = zoom.toDouble(),
                                            sampledColor = if (replaceBackground) sampledColor else null,
                                            replacementColor = replacementColor,
                                            tolerance = tolerance.roundToInt(),
                                            feather = feather.roundToInt(),
                                            baseName = baseName
                                        )
                                        val saved = onExport(request)
                                        result = saved
                                        status = "已完成：${saved.outputs.size} 张证件照和 ZIP 均已保存。"
                                    } catch (error: Exception) {
                                        status = error.message ?: "导出失败，请检查图片和规格。"
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        },
                        enabled = !busy && uri != null && preview != null && validVariants && backgroundReady && baseName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "正在导出…" else "生成证件照并打包 ZIP") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") }
                    Spacer(Modifier.width(8.dp))
                    Text("本地处理 · 原图只读 · 最多 6 个规格", fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), fontSize = 11.sp)
            Text(String.format(Locale.ROOT, "%.2f", value), fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

private fun formatZipBytes(bytes: Long): String = when {
    bytes < 0L -> "大小未知"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
}
