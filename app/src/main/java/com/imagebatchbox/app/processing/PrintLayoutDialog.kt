package com.imagebatchbox.app.processing

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
import com.imagebatchbox.core.PrintLayoutSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun PrintLayoutDialog(
    uris: List<Uri>,
    onPick: () -> Unit,
    onDismiss: () -> Unit,
    onExport: suspend (PrintLayoutRequest) -> PrintLayoutResult,
    onSharePdf: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<PrintPhotoInfo>>(emptyList()) }
    var photoCopyTexts by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<PrintLayoutResult?>(null) }
    var paperId by remember { mutableStateOf("a4") }
    var defaultCopiesText by remember { mutableStateOf("4") }
    var customWidthText by remember { mutableStateOf("210") }
    var customHeightText by remember { mutableStateOf("297") }
    var sizeScale by remember { mutableStateOf(100f) }
    var margin by remember { mutableStateOf(5f) }
    var gap by remember { mutableStateOf(3f) }
    var cutMarks by remember { mutableStateOf(true) }
    var baseName by remember { mutableStateOf("ID_Photo_Print") }

    fun invalidateOutput() {
        result = null
        status = ""
    }

    fun movePhoto(from: Int, to: Int) {
        if (from !in photos.indices || to !in photos.indices || from == to) return
        photos = photos.toMutableList().apply { add(to, removeAt(from)) }
        photoCopyTexts = photoCopyTexts.toMutableList().apply {
            if (from in indices && to in indices) add(to, removeAt(from))
        }
        invalidateOutput()
    }

    LaunchedEffect(uris) {
        photos = emptyList()
        photoCopyTexts = emptyList()
        result = null
        status = ""
        loadError = ""
        if (uris.isEmpty()) return@LaunchedEffect
        loading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                PrintLayoutEngine.inspectPhotos(context, uris)
            }
            photos = loaded
            val initialCopies = defaultCopiesText.toIntOrNull()?.coerceIn(1, 20) ?: 4
            photoCopyTexts = loaded.map { initialCopies.toString() }
        } catch (error: Exception) {
            loadError = error.message ?: "读取照片信息失败"
        } finally {
            loading = false
        }
    }

    val photoCopies = photoCopyTexts.map { it.toIntOrNull() ?: 0 }
    val copiesValid = photos.isNotEmpty() &&
        photoCopies.size == photos.size &&
        photoCopies.all { it in 1..PrintLayoutSpec.MAX_COPIES_PER_PHOTO } &&
        photoCopies.sum() <= PrintLayoutSpec.MAX_PLACEMENTS

    val paperResult = remember(paperId, customWidthText, customHeightText) {
        runCatching {
            if (paperId == "custom") {
                val width = customWidthText.toDoubleOrNull()
                    ?: throw IllegalArgumentException("请输入有效的纸张宽度")
                val height = customHeightText.toDoubleOrNull()
                    ?: throw IllegalArgumentException("请输入有效的纸张高度")
                PrintLayoutSpec.customPaper("自定义纸张", width, height)
            } else {
                PrintLayoutSpec.findPaper(paperId)
                    ?: throw IllegalArgumentException("请选择有效纸张规格")
            }
        }
    }

    val previewResult = remember(
        photos, photoCopyTexts, paperId, customWidthText, customHeightText,
        sizeScale, margin, gap
    ) {
        if (!copiesValid) {
            null
        } else {
            runCatching {
                val paper = paperResult.getOrThrow()
                val scale = sizeScale / 100.0
                val items = photos.mapIndexed { index, photo ->
                    PrintLayoutSpec.Photo(
                        photo.uri.toString(),
                        photo.widthMm * scale,
                        photo.heightMm * scale,
                        photoCopies[index]
                    )
                }
                PrintLayoutSpec.layout(items, paper, margin.toDouble(), gap.toDouble())
            }
        }
    }
    val layout = previewResult?.getOrNull()
    val layoutError = previewResult?.exceptionOrNull()?.message
        ?: paperResult.exceptionOrNull()?.message
    val ready = layout != null && photos.isNotEmpty() && copiesValid &&
        !loading && !busy && baseName.isNotBlank()

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().heightIn(max = 760.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("证件照打印排版工作站", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "本地 PDF · A4 / A5 / Letter / 4×6 / 5×7 · 自定义纸张",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (uris.isEmpty()) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "选择已制作的证件照 JPEG。支持最多 20 个文件，自动读取照片像素和 DPI。",
                            modifier = Modifier.padding(12.dp),
                            fontSize = 12.sp
                        )
                    }
                } else {
                    Text("已选 ${photos.size} / 20 张照片", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    if (loading) {
                        Text("正在读取图片尺寸和 DPI…", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    if (loadError.isNotBlank()) {
                        Text(loadError, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                    photos.forEachIndexed { index, photo ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${index + 1}. ${photo.displayName.take(44)}",
                                        modifier = Modifier.weight(1f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    TextButton(
                                        onClick = { movePhoto(index, index - 1) },
                                        enabled = !busy && index > 0
                                    ) { Text("上移") }
                                    TextButton(
                                        onClick = { movePhoto(index, index + 1) },
                                        enabled = !busy && index < photos.lastIndex
                                    ) { Text("下移") }
                                }
                                Text(
                                    "${photo.pixelWidth}×${photo.pixelHeight}px · ${String.format(Locale.ROOT, "%.1f × %.1f mm", photo.widthMm, photo.heightMm)} · ${photo.dpi} DPI",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (photo.dpiSource == "默认估算") {
                                    Text(
                                        "未检测到打印 DPI，暂按 300 DPI 估算物理尺寸。",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    Text("DPI 来源：${photo.dpiSource}", fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedTextField(
                                    value = photoCopyTexts.getOrNull(index) ?: "",
                                    onValueChange = { value ->
                                        photoCopyTexts = photoCopyTexts.toMutableList().apply {
                                            if (index in indices) this[index] = value.filter(Char::isDigit).take(2)
                                        }
                                        invalidateOutput()
                                    },
                                    label = { Text("此照片份数（1–20）") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val currentCopies = photoCopies.getOrNull(index) ?: 0
                                if (currentCopies !in 1..20) {
                                    Text("请输入 1–20 的整数。", color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    if (photoCopies.sum() > PrintLayoutSpec.MAX_PLACEMENTS) {
                        Text(
                            "总份数超过 ${PrintLayoutSpec.MAX_PLACEMENTS} 个排版位置，请减少份数。",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 10.sp
                        )
                    }
                }

                OutlinedButton(
                    onClick = onPick,
                    enabled = !busy && !loading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (uris.isEmpty()) "选择证件照" else "重新选择照片") }

                Text("纸张规格", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PrintLayoutSpec.papers().forEach { preset ->
                        FilterChip(
                            selected = paperId == preset.id,
                            onClick = { paperId = preset.id; invalidateOutput() },
                            label = { Text(preset.label) }
                        )
                    }
                    FilterChip(
                        selected = paperId == "custom",
                        onClick = { paperId = "custom"; invalidateOutput() },
                        label = { Text("自定义") }
                    )
                }
                if (paperId == "custom") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customWidthText,
                            onValueChange = { customWidthText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(7); invalidateOutput() },
                            label = { Text("宽度 mm") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customHeightText,
                            onValueChange = { customHeightText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(7); invalidateOutput() },
                            label = { Text("高度 mm") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        "支持 50–500 mm；宽度可大于高度以生成横向纸张。",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                paperResult.getOrNull()?.let { paper ->
                    Text(
                        "${paper.label} · ${String.format(Locale.ROOT, "%.1f × %.1f mm", paper.widthMm, paper.heightMm)}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text("批量设置份数", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = defaultCopiesText,
                        onValueChange = { defaultCopiesText = it.filter(Char::isDigit).take(2) },
                        label = { Text("默认份数") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val count = defaultCopiesText.toIntOrNull()
                            if (count != null && count in 1..20) {
                                photoCopyTexts = List(photos.size) { count.toString() }
                                invalidateOutput()
                            }
                        },
                        enabled = photos.isNotEmpty() && !busy &&
                            (defaultCopiesText.toIntOrNull()?.let { it in 1..20 } == true)
                    ) { Text("应用到全部") }
                }

                SliderLine("打印尺寸比例", sizeScale, 25f..150f, "${sizeScale.roundToInt()}%") {
                    sizeScale = it
                    invalidateOutput()
                }
                SliderLine("页面边距", margin, 2f..15f, String.format(Locale.ROOT, "%.1f mm", margin)) {
                    margin = it
                    invalidateOutput()
                }
                SliderLine("照片间距", gap, 1f..8f, String.format(Locale.ROOT, "%.1f mm", gap)) {
                    gap = it
                    invalidateOutput()
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = cutMarks,
                        onCheckedChange = { cutMarks = it; invalidateOutput() }
                    )
                    Column(Modifier.weight(1f)) {
                        Text("添加裁切辅助线", fontSize = 12.sp)
                        Text("细短角标，不覆盖照片内容", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Text("排版预览", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (layout != null) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "${layout.paper.label} · ${layout.pages.size} 页 · ${layout.totalCopies} 张",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            PrintPagePreview(layout, cutMarks)
                            Text(
                                "预览显示第 1 页。照片顺序按上方列表排列；每张照片可单独设置份数。",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (layoutError != null) {
                    Text(
                        "当前参数无法排版：$layoutError。可减少尺寸比例、边距或份数。",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp
                    )
                } else {
                    Text("选择照片并设置参数后显示排版预览。", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Text(
                    "打印提示：在打印机设置中选择“实际大小 / 100%”，关闭“适合页面”或自动缩放。PDF 页面以标准物理纸张尺寸生成。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedTextField(
                    value = baseName,
                    onValueChange = { baseName = it.take(48); result = null },
                    label = { Text("PDF 文件名前缀") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (busy) {
                    Text("正在逐页渲染照片并验证 PDF…", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary)
                }
                if (status.isNotBlank()) {
                    Text(status, fontSize = 11.sp,
                        color = if (result == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                result?.let { saved ->
                    Text(
                        "完成：${saved.pageCount} 页 · ${saved.totalCopies} 张照片 · ${formatPrintBytes(saved.bytes)}",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    Text(
                        "保存位置：Download/ImageBatchBox/PrintLayouts/${saved.fileName}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { onSharePdf(saved.uri) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("分享 PDF 文件") }
                }

                Button(
                    onClick = {
                        if (ready) {
                            scope.launch {
                                busy = true
                                result = null
                                status = ""
                                try {
                                    val request = PrintLayoutRequest(
                                        photos = photos,
                                        paperId = paperId,
                                        photoCopies = photoCopies,
                                        customPaperWidthMm = if (paperId == "custom") customWidthText.toDoubleOrNull() else null,
                                        customPaperHeightMm = if (paperId == "custom") customHeightText.toDoubleOrNull() else null,
                                        customPaperLabel = "自定义纸张",
                                        sizeScalePercent = sizeScale.roundToInt(),
                                        marginMm = margin.toDouble(),
                                        gapMm = gap.toDouble(),
                                        cutMarks = cutMarks,
                                        baseName = baseName
                                    )
                                    val saved = onExport(request)
                                    result = saved
                                    status = "PDF 已保存并通过页数校验。"
                                } catch (error: Exception) {
                                    status = error.message ?: "PDF 导出失败，请检查照片和纸张参数。"
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (busy) "正在生成 PDF…" else "生成打印 PDF") }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") }
                    Spacer(Modifier.width(8.dp))
                    Text("纯本地处理 · 原图只读 · 最多 300 个排版位置",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SliderLine(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), fontSize = 11.sp)
            Text(valueLabel, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun PrintPagePreview(layout: PrintLayoutSpec.Layout, cutMarks: Boolean) {
    Canvas(modifier = Modifier.fillMaxWidth().height(220.dp)) {
        val pageWidth = layout.paper.widthMm.toFloat()
        val pageHeight = layout.paper.heightMm.toFloat()
        val scale = min(size.width / pageWidth, size.height / pageHeight)
        val width = pageWidth * scale
        val height = pageHeight * scale
        val left = (size.width - width) / 2f
        val top = (size.height - height) / 2f
        drawRect(Color.White, Offset(left, top), Size(width, height))
        drawRect(
            Color(0xff687783),
            Offset(left, top),
            Size(width, height),
            style = Stroke(width = 1.dp.toPx())
        )
        layout.pages.firstOrNull()?.placements?.forEach { placement ->
            val x = left + placement.xMm.toFloat() * scale
            val y = top + placement.yMm.toFloat() * scale
            val photoWidth = placement.widthMm.toFloat() * scale
            val photoHeight = placement.heightMm.toFloat() * scale
            drawRect(
                Color(0xffe7edf2),
                Offset(x, y),
                Size(photoWidth, photoHeight)
            )
            drawRect(
                Color(0xff526575),
                Offset(x, y),
                Size(photoWidth, photoHeight),
                style = Stroke(width = 0.8.dp.toPx())
            )
            if (cutMarks) {
                val mark = 3.0f
                val offset = 1.0f
                val ink = Color(0xff25313a)
                drawLine(ink, Offset(x - mark - offset, y), Offset(x - offset, y), 0.7.dp.toPx())
                drawLine(ink, Offset(x, y - mark - offset), Offset(x, y - offset), 0.7.dp.toPx())
                drawLine(ink, Offset(x + photoWidth + offset, y), Offset(x + photoWidth + offset + mark, y), 0.7.dp.toPx())
                drawLine(ink, Offset(x + photoWidth, y - mark - offset), Offset(x + photoWidth, y - offset), 0.7.dp.toPx())
                drawLine(ink, Offset(x - mark - offset, y + photoHeight), Offset(x - offset, y + photoHeight), 0.7.dp.toPx())
                drawLine(ink, Offset(x, y + photoHeight + offset), Offset(x, y + photoHeight + offset + mark), 0.7.dp.toPx())
                drawLine(ink, Offset(x + photoWidth + offset, y + photoHeight), Offset(x + photoWidth + offset + mark, y + photoHeight), 0.7.dp.toPx())
                drawLine(ink, Offset(x + photoWidth, y + photoHeight + offset), Offset(x + photoWidth, y + photoHeight + offset + mark), 0.7.dp.toPx())
            }
        }
    }
}

private fun formatPrintBytes(bytes: Long): String = when {
    bytes < 0L -> "大小未知"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
}
