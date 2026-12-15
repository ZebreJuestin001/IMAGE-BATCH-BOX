package com.imagebatchbox.app.processing

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun GridPhotoSplitDialog(
    uri: Uri?,
    onPick: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    onSplit: suspend (Int, Int, String) -> GridSplitResult,
    onShareImages: (List<Uri>) -> Unit,
    onShareZip: (Uri) -> Unit
) {
    val context = LocalContext.current
    var rowsText by remember { mutableStateOf("3") }
    var columnsText by remember { mutableStateOf("3") }
    var baseName by remember { mutableStateOf("ImageBatchBox_Split") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<GridSplitResult?>(null) }
    val rows = rowsText.toIntOrNull()
    val columns = columnsText.toIntOrNull()
    val validGrid = rows != null && columns != null &&
        rows in 2..10 && columns in 2..10 && rows * columns <= 64
    val preview by produceState<Bitmap?>(initialValue = null, uri) {
        value = uri?.let { selected ->
            withContext(Dispatchers.IO) { GridPhotoSplitEngine.loadPreview(context, selected) }
        }
    }
    DisposableEffect(preview) {
        onDispose { preview?.takeIf { !it.isRecycled }?.recycle() }
    }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("九宫格与图片分割工作站", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "单张图片切成独立 PNG 文件，并同时生成 ZIP。超大图会按设备内存预算缩放；原图不会被修改。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (uri == null) {
                    Card(modifier = Modifier.fillMaxWidth().heightIn(min = 92.dp)) {
                        Box(modifier = Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
                            Text("请选择一张图片开始分割", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("选择图片") }
                } else {
                    Text(
                        uri.lastPathSegment?.substringAfterLast('/')?.takeLast(52) ?: "已选择图片",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (preview != null) {
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .aspectRatio(preview!!.width.toFloat() / preview!!.height.toFloat())
                        ) {
                            Image(
                                bitmap = preview!!.asImageBitmap(),
                                contentDescription = "图片分割网格预览",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Canvas(Modifier.matchParentSize()) {
                                val lineColor = Color.White.copy(alpha = 0.95f)
                                for (column in 1 until (columns ?: 1).coerceIn(1, 10)) {
                                    val x = size.width * column / (columns ?: 1).coerceAtLeast(1)
                                    drawLine(lineColor, androidx.compose.ui.geometry.Offset(x, 0f),
                                        androidx.compose.ui.geometry.Offset(x, size.height), strokeWidth = 2.dp.toPx())
                                }
                                for (row in 1 until (rows ?: 1).coerceIn(1, 10)) {
                                    val y = size.height * row / (rows ?: 1).coerceAtLeast(1)
                                    drawLine(lineColor, androidx.compose.ui.geometry.Offset(0f, y),
                                        androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 2.dp.toPx())
                                }
                            }
                        }
                    } else {
                        Text("无法生成预览；仍可尝试分割，若格式不支持会给出提示。", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = rowsText == "2" && columnsText == "2",
                            onClick = { rowsText = "2"; columnsText = "2"; result = null; status = "" },
                            label = { Text("2×2") })
                        FilterChip(selected = rowsText == "3" && columnsText == "3",
                            onClick = { rowsText = "3"; columnsText = "3"; result = null; status = "" },
                            label = { Text("3×3") })
                        FilterChip(selected = rowsText == "4" && columnsText == "4",
                            onClick = { rowsText = "4"; columnsText = "4"; result = null; status = "" },
                            label = { Text("4×4") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = rowsText,
                            onValueChange = { rowsText = it.filter(Char::isDigit).take(2); result = null; status = "" },
                            label = { Text("行数 (2–10)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = columnsText,
                            onValueChange = { columnsText = it.filter(Char::isDigit).take(2); result = null; status = "" },
                            label = { Text("列数 (2–10)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (!validGrid) {
                        Text("行列必须为 2–10，且切片总数不能超过 64。", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                    OutlinedTextField(
                        value = baseName,
                        onValueChange = { baseName = it.take(48); result = null; status = "" },
                        label = { Text("文件名前缀") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onPick(); result = null; status = "" }, modifier = Modifier.weight(1f)) {
                            Text("更换图片")
                        }
                        OutlinedButton(onClick = { onClear(); result = null; status = "" }, modifier = Modifier.weight(1f)) {
                            Text("移除图片")
                        }
                    }
                    if (busy) {
                        Text("正在生成 PNG 切片并打包 ZIP，请保持应用打开…", fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    if (status.isNotBlank()) {
                        Text(status, fontSize = 12.sp,
                            color = if (result == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                    result?.let { saved ->
                        Text(
                            "完成：${saved.tileUris.size} 张 PNG · 处理尺寸 ${saved.processedWidth} × ${saved.processedHeight}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Text("图片：Pictures/ImageBatchBox/Split", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("压缩包：Download/ImageBatchBox/Split · ${formatZipSize(saved.zipBytes)}",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { onShareImages(saved.tileUris) }, modifier = Modifier.fillMaxWidth()) {
                            Text("分享全部切片")
                        }
                        OutlinedButton(onClick = { onShareZip(saved.zipUri) }, modifier = Modifier.fillMaxWidth()) {
                            Text("分享 ZIP 压缩包")
                        }
                    }
                    Button(
                        onClick = {
                            if (rows != null && columns != null) {
                                scope.launch {
                                    busy = true
                                    result = null
                                    status = ""
                                    try {
                                        val saved = onSplit(rows, columns, baseName)
                                        result = saved
                                        status = "已完成：${saved.tileUris.size} 张切片和 ZIP 均已保存。"
                                    } catch (error: Exception) {
                                        status = error.message ?: "分割失败，请检查图片。"
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        },
                        enabled = !busy && uri != null && validGrid && baseName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "正在分割…" else "生成切片并保存 ZIP") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") }
                    Spacer(Modifier.width(8.dp))
                    Text("本地处理 · PNG 编码无损 · 最多 64 片", fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun formatZipSize(bytes: Long): String {
    if (bytes < 0L) return "大小未知"
    if (bytes < 1024L) return String.format(Locale.ROOT, "%d B", bytes)
    if (bytes < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
}
