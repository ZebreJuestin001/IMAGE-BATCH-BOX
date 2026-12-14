package com.imagebatchbox.app

import android.content.Intent
import android.content.ClipData
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imagebatchbox.app.processing.ImageCrop
import com.imagebatchbox.app.processing.ImageTransform
import com.imagebatchbox.app.processing.OutputFormat
import com.imagebatchbox.app.processing.ProcessOptions
import com.imagebatchbox.app.processing.RedactionRect
import com.imagebatchbox.app.ui.ImageBatchViewModel
import com.imagebatchbox.app.ui.ImageEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel: ImageBatchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        collectIncoming(intent)
        setContent { ImageBatchBoxScreen(viewModel, ::shareOutputs) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        collectIncoming(intent)
    }

    private fun shareOutputs(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val sendIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        val clip = ClipData.newUri(contentResolver, "Processed images", uris.first())
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        sendIntent.clipData = clip
        sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(sendIntent, "分享已处理图片"))
    }

    private fun collectIncoming(intent: Intent?) {
        if (intent == null) return
        val fromExtras = when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
            else -> emptyList()
        }
        // Some file managers populate ClipData even when EXTRA_STREAM is absent.
        val fromClipData = intent.clipData?.let { clip ->
            (0 until clip.itemCount).mapNotNull { index -> clip.getItemAt(index).uri }
        }.orEmpty()
        val fromData = if (intent.action == Intent.ACTION_SEND) listOfNotNull(intent.data) else emptyList()
        val incoming = (fromExtras + fromClipData + fromData).distinct()
        incoming.forEach { uri ->
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: Exception) { /* Some share providers grant only temporary access. */ }
        }
        if (incoming.isNotEmpty()) viewModel.addImages(incoming)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageBatchBoxScreen(viewModel: ImageBatchViewModel, onShareOutputs: (List<Uri>) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: Exception) { /* Keep the temporary grant for this session. */ }
        }
        viewModel.addImages(uris)
    }

    var quality by remember { mutableStateOf(0.85f) }
    var maxDimension by remember { mutableStateOf("2048") }
    var targetKb by remember { mutableStateOf("0") }
    var template by remember { mutableStateOf("{name}_processed_{index}") }
    var format by remember { mutableStateOf(OutputFormat.JPEG) }
    var editing by remember { mutableStateOf<ImageEntry?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text("IMAGE BATCH BOX", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("本地图片批量处理箱 · Phase 1.3", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            })
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("本地优先 · 原图只读", fontWeight = FontWeight.SemiBold)
                    Text("图片不会上传到云端。处理结果保存为新副本；本版本不提供全局拦截其他应用分享的能力。", fontSize = 12.sp)
                }
            }

            if (state.isRestoring) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("正在恢复本地图片队列…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { picker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f), enabled = !state.isProcessing && !state.isRestoring) {
                    Text("导入图片")
                }
                OutlinedButton(onClick = { viewModel.scanDuplicates() }, enabled = state.images.isNotEmpty() && !state.isProcessing && !state.isScanning && !state.isRestoring) {
                    Text(if (state.isScanning) "扫描中…" else "查找重复")
                }
            }
            if (state.canResume && !state.isProcessing) {
                OutlinedButton(onClick = { viewModel.resumeInterrupted() }, modifier = Modifier.fillMaxWidth()) {
                    Text("继续未完成队列（跳过已完成图片）")
                }
            }

            if (state.images.isNotEmpty()) {
                Text("图片队列 · ${state.images.size} 张 · 已选 ${state.images.count { it.selected }} 张", fontWeight = FontWeight.SemiBold)
                Card(modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 230.dp)) {
                    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.images, key = { it.uri.toString() }) { item ->
                            ImageRow(
                                item = item,
                                redactionCount = viewModel.redactionsFor(item.uri).size,
                                onToggle = { viewModel.toggleSelected(item.uri) },
                                onEditRedaction = { editing = item }
                            )
                        }
                    }
                }
            } else {
                Card(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("还没有导入图片", fontWeight = FontWeight.SemiBold)
                            Text("从相册或文件管理器选择多张图片。", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
            }

            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("批处理参数", fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("JPEG质量 ${ (quality * 100).roundToInt() }%", modifier = Modifier.weight(1f), fontSize = 13.sp)
                        Slider(value = quality, onValueChange = { quality = it }, valueRange = 0.35f..1f, modifier = Modifier.weight(1.3f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = maxDimension, onValueChange = { maxDimension = it.filter(Char::isDigit).take(5) },
                            label = { Text("最长边 px") }, modifier = Modifier.weight(1f), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        OutlinedTextField(
                            value = targetKb, onValueChange = { targetKb = it.filter(Char::isDigit).take(7) },
                            label = { Text("目标 KB (0=不限)") }, modifier = Modifier.weight(1f), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutputFormat.entries.forEach { option ->
                            FilterChip(selected = format == option, onClick = { format = option }, label = { Text(option.name) })
                        }
                    }
                    OutlinedTextField(
                        value = template, onValueChange = { template = it.take(100) },
                        label = { Text("输出命名模板") }, modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    Text("变量：{name} {index} {date} {width} {height} {format} {hash8}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = {
                            val dimension = maxDimension.toIntOrNull()?.coerceIn(320, 4096) ?: 2048
                            val kb = targetKb.toLongOrNull()?.coerceAtLeast(0) ?: 0
                            viewModel.processSelected(ProcessOptions(
                                quality = (quality * 100).roundToInt(), maxDimension = dimension,
                                targetBytes = kb * 1024L, format = format,
                                nameTemplate = template.ifBlank { "{name}_processed_{index}" },
                                stripMetadata = true
                            ))
                        },
                        enabled = state.images.any { it.selected } && !state.isProcessing,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (state.isProcessing) "正在处理…" else "处理所选图片并导出副本") }
                    if (state.lastOutputUris.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { onShareOutputs(state.lastOutputUris) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isProcessing
                        ) { Text("分享已知 EXIF 字段复查通过的 ${state.lastOutputUris.size} 张结果") }
                        Text("说明：这只代表已知 EXIF 隐私字段复查通过，不代表图片画面中没有人脸、证件、二维码或其他敏感内容；本阶段请人工检查画面。", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (state.isProcessing) {
                        LinearProgressIndicator(
                            progress = if (state.progressTotal == 0) 0f else state.progressDone.toFloat() / state.progressTotal,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(state.statusMessage, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (state.duplicateGroups.isNotEmpty()) {
                Card {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("精确重复图片（仅标记）", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        state.duplicateGroups.forEachIndexed { index, group ->
                            Text("${index + 1}. ${group.joinToString("、")}", fontSize = 11.sp)
                        }
                    }
                }
            }

            if (history.isNotEmpty()) {
                Text("最近任务", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(history.take(3).joinToString("   ·   ") { "${it.sourceName}: ${it.status}" }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    editing?.let { item ->
        RedactionEditorDialog(
            item = item,
            initial = viewModel.redactionsFor(item.uri),
            initialTransform = viewModel.transformFor(item.uri),
            onDismiss = { editing = null },
            onSave = { rects, transform ->
                viewModel.setRedactions(item.uri, rects)
                viewModel.setTransform(item.uri, transform)
                editing = null
            }
        )
    }
}

@Composable
private fun ImageRow(item: ImageEntry, redactionCount: Int, onToggle: () -> Unit, onEditRedaction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(10.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = item.selected, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1)
            Text("${item.width} × ${item.height} · ${formatBytes(item.sizeBytes)} · ${item.status}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (redactionCount > 0) Text("手动打码区域：$redactionCount", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
            if (item.transform.hasChanges()) Text(
                "已设置旋转/翻转/裁剪",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.primary
            )
            if (!item.error.isNullOrBlank() && item.status == "FAILED") Text(item.error, fontSize = 10.sp, color = MaterialTheme.colorScheme.error, maxLines = 2)
        }
        TextButton(onClick = onEditRedaction) { Text("编辑", fontSize = 11.sp) }
    }
}

@Composable
private fun RedactionEditorDialog(
    item: ImageEntry,
    initial: List<RedactionRect>,
    initialTransform: ImageTransform,
    onDismiss: () -> Unit,
    onSave: (List<RedactionRect>, ImageTransform) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var basePreview by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var rects by remember(item.uri) { mutableStateOf(initial) }
    var rotationDegrees by remember(item.uri) { mutableStateOf(initialTransform.rotationDegrees) }
    var flipHorizontal by remember(item.uri) { mutableStateOf(initialTransform.flipHorizontal) }
    var flipVertical by remember(item.uri) { mutableStateOf(initialTransform.flipVertical) }
    var crop by remember(item.uri) { mutableStateOf(initialTransform.crop) }
    var mode by remember(item.uri) { mutableStateOf("REDACT") }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(item.uri) {
        basePreview = withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val orientation = try {
                    resolver.openInputStream(item.uri)?.use { input ->
                        ExifInterface(input).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL
                        )
                    } ?: ExifInterface.ORIENTATION_NORMAL
                } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while (max(bounds.outWidth / sample, bounds.outHeight / sample) > 1200 && sample < (1 shl 20)) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inMutable = true
                }
                val decoded = resolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: return@withContext null
                val matrix = Matrix()
                when (orientation) {
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
                    ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
                }
                val oriented = if (
                    orientation == ExifInterface.ORIENTATION_NORMAL ||
                    orientation == ExifInterface.ORIENTATION_UNDEFINED
                ) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (oriented !== decoded) decoded.recycle()
                oriented
            } catch (_: Exception) { null }
        }
    }

    LaunchedEffect(basePreview, rotationDegrees, flipHorizontal, flipVertical) {
        val base = basePreview ?: return@LaunchedEffect
        val transformed = withContext(Dispatchers.Default) {
            if (rotationDegrees == 0 && !flipHorizontal && !flipVertical) {
                base
            } else {
                val matrix = Matrix().apply {
                    setRotate(rotationDegrees.toFloat())
                    postScale(
                        if (flipHorizontal) -1f else 1f,
                        if (flipVertical) -1f else 1f
                    )
                }
                Bitmap.createBitmap(base, 0, 0, base.width, base.height, matrix, true)
            }
        }
        val previous = previewBitmap
        previewBitmap = transformed
        if (previous != null && previous !== base && previous !== transformed && !previous.isRecycled) {
            previous.recycle()
        }
    }

    DisposableEffect(item.uri) {
        onDispose {
            val base = basePreview
            val current = previewBitmap
            if (current != null && current !== base && !current.isRecycled) current.recycle()
            if (base != null && !base.isRecycled) base.recycle()
        }
    }

    val previewImage = remember(previewBitmap) { previewBitmap?.asImageBitmap() }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), tonalElevation = 5.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("图片编辑与隐私打码", fontWeight = FontWeight.Bold)
                Text(
                    "旋转、翻转和裁剪仅作用于导出副本。打码区域会写入不透明黑色像素。",
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        rotationDegrees = (rotationDegrees + 90) % 360
                        rects = rects.map(::rotateRectClockwise)
                        crop = rotateCropClockwise(crop)
                    }) {
                        Text("旋转 90°", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = {
                        flipHorizontal = !flipHorizontal
                        rects = rects.map(::flipRectHorizontally)
                        crop = flipCropHorizontally(crop)
                    }) {
                        Text("水平翻转", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = {
                        flipVertical = !flipVertical
                        rects = rects.map(::flipRectVertically)
                        crop = flipCropVertically(crop)
                    }) {
                        Text("垂直翻转", fontSize = 11.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == "REDACT",
                        onClick = { mode = "REDACT" },
                        label = { Text("隐私打码") }
                    )
                    FilterChip(
                        selected = mode == "CROP",
                        onClick = { mode = "CROP" },
                        label = { Text("裁剪") }
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        rotationDegrees = 0
                        flipHorizontal = false
                        flipVertical = false
                        crop = null
                        rects = emptyList()
                    }) { Text("全部重置") }
                }
                Text(
                    if (mode == "CROP") "在图片上拖动，框选要保留的区域（宽、高至少为图片的 5%）。"
                    else "在图片上拖动，框选需要永久遮盖的敏感区域。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (previewImage != null) {
                    val image = previewImage
                    Canvas(
                        modifier = Modifier.fillMaxWidth().height(320.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .pointerInput(image, mode, rects, crop) {
                                detectDragGestures(
                                    onDragStart = { dragStart = it; dragEnd = it },
                                    onDrag = { change, _ -> dragEnd = change.position; change.consume() },
                                    onDragEnd = {
                                        val start = dragStart
                                        val end = dragEnd
                                        if (start != null && end != null) {
                                            val selected = dragToNormalized(
                                                start, end, image.width.toFloat(), image.height.toFloat(),
                                                size.width.toFloat(), size.height.toFloat()
                                            )
                                            if (mode == "CROP") {
                                                val candidate = ImageCrop(
                                                    selected.left, selected.top, selected.right, selected.bottom
                                                )
                                                if (candidate.isUsable()) crop = candidate.normalized()
                                            } else if (
                                                selected.right - selected.left > 0.01f &&
                                                selected.bottom - selected.top > 0.01f
                                            ) {
                                                rects = rects + selected
                                            }
                                        }
                                        dragStart = null
                                        dragEnd = null
                                    }
                                )
                            }
                    ) {
                        val fit = fitRect(image.width.toFloat(), image.height.toFloat(), size.width, size.height)
                        drawImage(
                            image,
                            dstOffset = IntOffset(fit.left.roundToInt(), fit.top.roundToInt()),
                            dstSize = IntSize(fit.width.roundToInt(), fit.height.roundToInt())
                        )
                        rects.forEach { r ->
                            drawRect(
                                Color.Black,
                                Offset(fit.left + r.left * fit.width, fit.top + r.top * fit.height),
                                androidx.compose.ui.geometry.Size(
                                    (r.right - r.left) * fit.width,
                                    (r.bottom - r.top) * fit.height
                                )
                            )
                        }
                        crop?.let { r ->
                            drawRect(
                                Color.Green,
                                Offset(fit.left + r.left * fit.width, fit.top + r.top * fit.height),
                                androidx.compose.ui.geometry.Size(
                                    (r.right - r.left) * fit.width,
                                    (r.bottom - r.top) * fit.height
                                ),
                                style = Stroke(width = 4f)
                            )
                        }
                        if (dragStart != null && dragEnd != null) {
                            drawRect(
                                if (mode == "CROP") Color.Green else Color.Red,
                                Offset(min(dragStart!!.x, dragEnd!!.x), min(dragStart!!.y, dragEnd!!.y)),
                                androidx.compose.ui.geometry.Size(
                                    kotlin.math.abs(dragEnd!!.x - dragStart!!.x),
                                    kotlin.math.abs(dragEnd!!.y - dragStart!!.y)
                                ),
                                style = Stroke(width = 3f)
                            )
                        }
                    }
                } else {
                    Text("正在生成预览，或当前图片无法解码…", color = MaterialTheme.colorScheme.error)
                }
                Text(
                    "打码区域：${rects.size} · 裁剪：${if (crop == null) "未设置" else "已设置"} · 旋转：${rotationDegrees}°",
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { rects = rects.dropLast(1) },
                        enabled = rects.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("撤销打码") }
                    OutlinedButton(
                        onClick = { rects = emptyList() },
                        enabled = rects.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("清空打码") }
                    OutlinedButton(
                        onClick = { crop = null },
                        enabled = crop != null,
                        modifier = Modifier.weight(1f)
                    ) { Text("清除裁剪") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                    Button(
                        onClick = {
                            onSave(
                                rects,
                                ImageTransform(rotationDegrees, flipHorizontal, flipVertical, crop).normalized()
                            )
                        },
                        modifier = Modifier.weight(1f),
                        enabled = previewImage != null
                    ) { Text("保存编辑") }
                }
            }
        }
    }
}

private fun rotateRectClockwise(rect: RedactionRect): RedactionRect =
    RedactionRect(1f - rect.bottom, rect.left, 1f - rect.top, rect.right).normalized()

private fun flipRectHorizontally(rect: RedactionRect): RedactionRect =
    RedactionRect(1f - rect.right, rect.top, 1f - rect.left, rect.bottom).normalized()

private fun flipRectVertically(rect: RedactionRect): RedactionRect =
    RedactionRect(rect.left, 1f - rect.bottom, rect.right, 1f - rect.top).normalized()

private fun rotateCropClockwise(crop: ImageCrop?): ImageCrop? = crop?.let {
    val rect = rotateRectClockwise(RedactionRect(it.left, it.top, it.right, it.bottom))
    ImageCrop(rect.left, rect.top, rect.right, rect.bottom)
}

private fun flipCropHorizontally(crop: ImageCrop?): ImageCrop? = crop?.let {
    val rect = flipRectHorizontally(RedactionRect(it.left, it.top, it.right, it.bottom))
    ImageCrop(rect.left, rect.top, rect.right, rect.bottom)
}

private fun flipCropVertically(crop: ImageCrop?): ImageCrop? = crop?.let {
    val rect = flipRectVertically(RedactionRect(it.left, it.top, it.right, it.bottom))
    ImageCrop(rect.left, rect.top, rect.right, rect.bottom)
}

private fun fitRect(imageWidth: Float, imageHeight: Float, canvasWidth: Float, canvasHeight: Float): Rect {
    val scale = min(canvasWidth / imageWidth, canvasHeight / imageHeight)
    val width = imageWidth * scale
    val height = imageHeight * scale
    val left = (canvasWidth - width) / 2f
    val top = (canvasHeight - height) / 2f
    return Rect(left, top, left + width, top + height)
}

private fun dragToNormalized(
    start: Offset, end: Offset, imageWidth: Float, imageHeight: Float, canvasWidth: Float, canvasHeight: Float
): RedactionRect {
    val fit = fitRect(imageWidth, imageHeight, canvasWidth, canvasHeight)
    val left = min(start.x, end.x).coerceIn(fit.left, fit.right)
    val right = max(start.x, end.x).coerceIn(fit.left, fit.right)
    val top = min(start.y, end.y).coerceIn(fit.top, fit.bottom)
    val bottom = max(start.y, end.y).coerceIn(fit.top, fit.bottom)
    return RedactionRect(
        ((left - fit.left) / fit.width).coerceIn(0f, 1f),
        ((top - fit.top) / fit.height).coerceIn(0f, 1f),
        ((right - fit.left) / fit.width).coerceIn(0f, 1f),
        ((bottom - fit.top) / fit.height).coerceIn(0f, 1f)
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "大小未知"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024f * 1024f))
}
