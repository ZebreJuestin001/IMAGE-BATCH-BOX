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
import com.imagebatchbox.app.processing.ImageEnhancement
import com.imagebatchbox.app.processing.LongImageStitchDialog
import com.imagebatchbox.app.processing.LongImageStitcher
import com.imagebatchbox.app.processing.GridPhotoSplitDialog
import com.imagebatchbox.app.processing.GridPhotoSplitEngine
import com.imagebatchbox.app.processing.IdPhotoStudioDialog
import com.imagebatchbox.app.processing.IdPhotoStudioEngine
import com.imagebatchbox.app.processing.PrintLayoutDialog
import com.imagebatchbox.app.processing.PrintLayoutEngine
import com.imagebatchbox.app.processing.ImageEnhancementEngine
import com.imagebatchbox.app.processing.ImageFilter
import com.imagebatchbox.app.processing.ImageTransform
import com.imagebatchbox.app.processing.OutputFormat
import com.imagebatchbox.app.processing.WatermarkOptions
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
        setContent { ImageBatchBoxScreen(viewModel, ::shareOutputs, ::shareZip, ::sharePdf) }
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

    private fun shareZip(uri: Uri) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, "Image split ZIP", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(sendIntent, "分享切片 ZIP"))
    }

    private fun sharePdf(uri: Uri) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, "Photo print PDF", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(sendIntent, "分享打印 PDF"))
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
private fun ImageBatchBoxScreen(viewModel: ImageBatchViewModel, onShareOutputs: (List<Uri>) -> Unit, onShareZip: (Uri) -> Unit, onSharePdf: (Uri) -> Unit) {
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
    val watermarkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.setWatermarkImage(uri)
    }
    var stitchUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showStitchStudio by remember { mutableStateOf(false) }
    var splitUri by remember { mutableStateOf<Uri?>(null) }
    var showGridSplitStudio by remember { mutableStateOf(false) }
    var idPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var showIdPhotoStudio by remember { mutableStateOf(false) }
    val idPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: Exception) { /* Some providers grant temporary access only. */ }
            idPhotoUri = uri
        }
    }
    var printUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showPrintLayoutStudio by remember { mutableStateOf(false) }
    val printPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: Exception) { /* Some document providers grant temporary access only. */ }
        }
        printUris = uris.distinct().take(20)
    }
    val splitPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: Exception) { /* Some providers grant temporary access only. */ }
            splitUri = uri
        }
    }
    val stitchPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            catch (_: Exception) { /* Some document providers grant temporary access only. */ }
        }
        stitchUris = (stitchUris + uris).distinct().take(30)
    }

    var quality by remember { mutableStateOf(0.85f) }
    var maxDimension by remember { mutableStateOf("2048") }
    var targetKb by remember { mutableStateOf("0") }
    var template by remember { mutableStateOf("{name}_processed_{index}") }
    var format by remember { mutableStateOf(OutputFormat.JPEG) }
    var editing by remember { mutableStateOf<ImageEntry?>(null) }
    var batchOptions by remember { mutableStateOf(ProcessOptions()) }
    var previousBatchOptions by remember { mutableStateOf<ProcessOptions?>(null) }
    var sliderEditing by remember { mutableStateOf(false) }
    LaunchedEffect(state.isRestoring) {
        if (!state.isRestoring) {
            batchOptions = state.options
            quality = state.options.quality / 100f
            maxDimension = state.options.maxDimension.toString()
            targetKb = (state.options.targetBytes / 1024L).toString()
            template = state.options.nameTemplate
            format = state.options.format
        }
    }
    LaunchedEffect(state.options.watermark.imageUri) {
        if (!state.isRestoring) batchOptions = state.options
    }
    fun updateBatchOptions(next: ProcessOptions) {
        previousBatchOptions = batchOptions
        batchOptions = next
        viewModel.updateBatchOptions(next)
    }
    fun changeEnhancement(next: ImageEnhancement) {
        if (!sliderEditing) previousBatchOptions = batchOptions
        sliderEditing = true
        batchOptions = batchOptions.copy(enhancement = next.normalized())
        viewModel.updateBatchOptions(batchOptions)
    }
    fun finishEnhancementEdit() {
        sliderEditing = false
        viewModel.updateBatchOptions(batchOptions, persist = true)
    }
    fun currentBatchOptions(): ProcessOptions {
        val dimension = maxDimension.toIntOrNull()?.coerceIn(320, 4096) ?: 2048
        val kb = targetKb.toLongOrNull()?.coerceAtLeast(0) ?: 0
        return batchOptions.copy(
            quality = (quality * 100).roundToInt(),
            maxDimension = dimension,
            targetBytes = kb * 1024L,
            format = format,
            nameTemplate = template.ifBlank { "{name}_processed_{index}" },
            stripMetadata = true
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text("IMAGE BATCH BOX", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("本地图片批量处理箱 · Phase 1.7", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Card {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("长图拼接工作站", fontWeight = FontWeight.SemiBold)
                        Text("纵向 / 横向拼接 · 自动处理尺寸与内存限制", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { showStitchStudio = true }, enabled = !state.isProcessing && !state.isRestoring) {
                        Text("打开")
                    }
                }
            }

            Card {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("九宫格与图片分割工作站", fontWeight = FontWeight.SemiBold)
                        Text("2×2 / 3×3 / 4×4 / 自定义网格 · PNG + ZIP", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { showGridSplitStudio = true }, enabled = !state.isProcessing && !state.isRestoring) {
                        Text("打开")
                    }
                }
            }

            Card {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("证件照与背景工作站", fontWeight = FontWeight.SemiBold)
                        Text("常见尺寸 · 300/600 DPI · 纯色背景替换 · 多规格 ZIP", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { showIdPhotoStudio = true }, enabled = !state.isProcessing && !state.isRestoring) {
                        Text("打开")
                    }
                }
            }

            Card {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("证件照打印排版工作站", fontWeight = FontWeight.SemiBold)
                        Text("A4 / 4×6 相纸 · 混合规格 · 自动分页 · PDF", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(
                        onClick = { showPrintLayoutStudio = true },
                        enabled = !state.isProcessing && !state.isRestoring
                    ) { Text("打开") }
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
                    Divider()
                    Text("专业图像增强 · 统一应用于全部选中图片", fontWeight = FontWeight.SemiBold)
                    Text("亮度、对比度、饱和度、色温使用非破坏性参数；锐化和降噪逐行处理，避免创建整图像素副本。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    EnhancementSliderRow("亮度", batchOptions.enhancement.brightness, -100..100,
                        onChange = { changeEnhancement(batchOptions.enhancement.copy(brightness = it)) },
                        onFinished = ::finishEnhancementEdit)
                    EnhancementSliderRow("对比度", batchOptions.enhancement.contrast, -100..100,
                        onChange = { changeEnhancement(batchOptions.enhancement.copy(contrast = it)) },
                        onFinished = ::finishEnhancementEdit)
                    EnhancementSliderRow("饱和度", batchOptions.enhancement.saturation, -100..100,
                        onChange = { changeEnhancement(batchOptions.enhancement.copy(saturation = it)) },
                        onFinished = ::finishEnhancementEdit)
                    EnhancementSliderRow("色温", batchOptions.enhancement.temperature, -100..100,
                        onChange = { changeEnhancement(batchOptions.enhancement.copy(temperature = it)) },
                        onFinished = ::finishEnhancementEdit)
                    EnhancementSliderRow("锐化", batchOptions.enhancement.sharpen, 0..100,
                        onChange = { changeEnhancement(batchOptions.enhancement.copy(sharpen = it)) },
                        onFinished = ::finishEnhancementEdit)
                    EnhancementSliderRow("降噪", batchOptions.enhancement.denoise, 0..100,
                        onChange = { changeEnhancement(batchOptions.enhancement.copy(denoise = it)) },
                        onFinished = ::finishEnhancementEdit)
                    Text("基础滤镜", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    ImageFilter.entries.chunked(3).forEach { rowFilters ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowFilters.forEach { filter ->
                                FilterChip(
                                    selected = batchOptions.enhancement.filter == filter,
                                    onClick = { updateBatchOptions(batchOptions.copy(enhancement = batchOptions.enhancement.copy(filter = filter))) },
                                    label = { Text(filter.label, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    Divider()
                    Text("水印", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = batchOptions.watermark.text,
                        onValueChange = { updateBatchOptions(batchOptions.copy(watermark = batchOptions.watermark.copy(text = it))) },
                        label = { Text("文字水印（最多80字）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { watermarkPicker.launch(arrayOf("image/*")) }) { Text("选择图片水印") }
                        if (batchOptions.watermark.imageUri != null) {
                            Text("已选择图片", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                            TextButton(onClick = { viewModel.clearWatermarkImage(); batchOptions = batchOptions.copy(watermark = batchOptions.watermark.copy(imageUri = null)) }) {
                                Text("清除")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("水印不透明度 ${batchOptions.watermark.opacityPercent}%", modifier = Modifier.weight(1f), fontSize = 12.sp)
                        Slider(
                            value = batchOptions.watermark.opacityPercent.toFloat(),
                            onValueChange = { updateBatchOptions(batchOptions.copy(watermark = batchOptions.watermark.copy(opacityPercent = it.roundToInt()))) },
                            onValueChangeFinished = { viewModel.updateBatchOptions(batchOptions, persist = true) },
                            valueRange = 5f..100f,
                            modifier = Modifier.weight(1.3f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = batchOptions.watermark.tiled,
                            onCheckedChange = { updateBatchOptions(batchOptions.copy(watermark = batchOptions.watermark.copy(tiled = it))) }
                        )
                        Text("平铺水印", fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        Text("图片水印宽度 ${batchOptions.watermark.scalePercent}%", fontSize = 11.sp)
                    }
                    Slider(
                        value = batchOptions.watermark.scalePercent.toFloat(),
                        onValueChange = { updateBatchOptions(batchOptions.copy(watermark = batchOptions.watermark.copy(scalePercent = it.roundToInt()))) },
                        onValueChangeFinished = { viewModel.updateBatchOptions(batchOptions, persist = true) },
                        valueRange = 5f..60f
                    )
                    Text("单张预览会显示当前增强效果与水印；打码区域始终在水印之后执行。", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val previous = previousBatchOptions
                                if (previous != null) {
                                    batchOptions = previous
                                    viewModel.updateBatchOptions(previous, persist = true)
                                    previousBatchOptions = null
                                }
                            },
                            enabled = previousBatchOptions != null,
                            modifier = Modifier.weight(1f)
                        ) { Text("撤销上一步") }
                        OutlinedButton(
                            onClick = {
                                updateBatchOptions(batchOptions.copy(
                                    enhancement = ImageEnhancement(),
                                    watermark = WatermarkOptions()
                                ))
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("重置增强与水印") }
                        OutlinedButton(
                            onClick = { viewModel.updateBatchOptions(currentBatchOptions(), persist = true) },
                            modifier = Modifier.weight(1f)
                        ) { Text("保存参数") }
                    }
                    Button(
                        onClick = {
                            viewModel.processSelected(currentBatchOptions())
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

    if (showStitchStudio) {
        LongImageStitchDialog(
            uris = stitchUris,
            onPick = { stitchPicker.launch(arrayOf("image/*")) },
            onRemove = { index -> stitchUris = stitchUris.filterIndexed { itemIndex, _ -> itemIndex != index } },
            onMove = { from, to ->
                if (from in stitchUris.indices && to in stitchUris.indices) {
                    val reordered = stitchUris.toMutableList()
                    val item = reordered.removeAt(from)
                    reordered.add(to, item)
                    stitchUris = reordered
                }
            },
            onDismiss = { showStitchStudio = false },
            onStitch = { direction, spacing, background ->
                withContext(Dispatchers.IO) {
                    LongImageStitcher.stitchAndSave(context, stitchUris, direction, spacing, background)
                }
            },
            onShare = { uri -> onShareOutputs(listOf(uri)) }
        )
    }

    if (showGridSplitStudio) {
        GridPhotoSplitDialog(
            uri = splitUri,
            onPick = { splitPicker.launch(arrayOf("image/*")) },
            onClear = { splitUri = null },
            onDismiss = { showGridSplitStudio = false },
            onSplit = { rows, columns, baseName ->
                withContext(Dispatchers.IO) {
                    GridPhotoSplitEngine.splitAndSave(
                        context,
                        requireNotNull(splitUri) { "请先选择一张图片" },
                        rows,
                        columns,
                        baseName
                    )
                }
            },
            onShareImages = onShareOutputs,
            onShareZip = onShareZip
        )
    }

    if (showIdPhotoStudio) {
        IdPhotoStudioDialog(
            uri = idPhotoUri,
            onPick = { idPhotoPicker.launch(arrayOf("image/*")) },
            onDismiss = { showIdPhotoStudio = false },
            onExport = { request ->
                withContext(Dispatchers.IO) {
                    IdPhotoStudioEngine.exportBatch(
                        context,
                        requireNotNull(idPhotoUri) { "请先选择一张照片" },
                        request
                    )
                }
            },
            onShareImages = onShareOutputs,
            onShareZip = onShareZip
        )
    }

    if (showPrintLayoutStudio) {
        PrintLayoutDialog(
            uris = printUris,
            onPick = { printPicker.launch(arrayOf("image/*")) },
            onDismiss = { showPrintLayoutStudio = false },
            onExport = { request ->
                withContext(Dispatchers.IO) {
                    PrintLayoutEngine.exportPdf(context, request)
                }
            },
            onSharePdf = onSharePdf
        )
    }

    editing?.let { item ->
        RedactionEditorDialog(
            item = item,
            initial = viewModel.redactionsFor(item.uri),
            initialTransform = viewModel.transformFor(item.uri),
            enhancement = batchOptions.enhancement,
            watermark = batchOptions.watermark,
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
    enhancement: ImageEnhancement,
    watermark: WatermarkOptions,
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

    LaunchedEffect(basePreview, rotationDegrees, flipHorizontal, flipVertical, enhancement, watermark) {
        val base = basePreview ?: return@LaunchedEffect
        val transformed = withContext(Dispatchers.IO) {
            var working: Bitmap? = null
            try {
                val geometry = if (rotationDegrees == 0 && !flipHorizontal && !flipVertical) {
                    base.copy(Bitmap.Config.ARGB_8888, true)
                        ?: throw IllegalStateException("无法创建预览副本")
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
                working = geometry
                val enhanced = ImageEnhancementEngine.apply(geometry, enhancement)
                if (enhanced !== geometry) geometry.recycle()
                working = enhanced
                val marked = runCatching {
                    ImageEnhancementEngine.applyWatermark(context, enhanced, watermark)
                }.getOrDefault(enhanced)
                if (marked !== enhanced) enhanced.recycle()
                working = marked
                marked.also { working = null }
            } catch (_: Exception) {
                working?.takeIf { !it.isRecycled }?.recycle()
                base.copy(Bitmap.Config.ARGB_8888, true)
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
                    "预览包含当前批量调色、滤镜与水印。旋转、翻转和裁剪仅作用于导出副本；隐私打码在水印之后执行。",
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

@Composable
private fun EnhancementSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    onFinished: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label $value", modifier = Modifier.weight(1f), fontSize = 12.sp)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            onValueChangeFinished = onFinished,
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.weight(1.6f)
        )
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
