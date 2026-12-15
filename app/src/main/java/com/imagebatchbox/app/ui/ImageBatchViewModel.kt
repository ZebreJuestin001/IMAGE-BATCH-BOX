package com.imagebatchbox.app.ui

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.os.StatFs
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.imagebatchbox.app.data.BatchSessionStore
import com.imagebatchbox.app.data.StoredBatchSession
import com.imagebatchbox.app.data.StoredImage
import com.imagebatchbox.app.data.TaskDatabase
import com.imagebatchbox.app.data.TaskEntity
import com.imagebatchbox.app.processing.ImageProcessor
import com.imagebatchbox.app.processing.ImageTransform
import com.imagebatchbox.app.processing.ProcessOptions
import com.imagebatchbox.app.processing.WatermarkOptions
import com.imagebatchbox.app.processing.RedactionRect
import com.imagebatchbox.core.Hashing
import com.imagebatchbox.core.BatchResumePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID


data class ImageEntry(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val selected: Boolean = true,
    val status: String = "QUEUED",
    val outputUri: Uri? = null,
    val error: String? = null,
    val redactions: List<RedactionRect> = emptyList(),
    val transform: ImageTransform = ImageTransform()
)

data class BatchUiState(
    val images: List<ImageEntry> = emptyList(),
    val isProcessing: Boolean = false,
    val isRestoring: Boolean = true,
    val canResume: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val statusMessage: String = "正在恢复本地任务…",
    val duplicateGroups: List<List<String>> = emptyList(),
    val lastOutputUris: List<Uri> = emptyList(),
    val isScanning: Boolean = false,
    val options: ProcessOptions = ProcessOptions()
)

class ImageBatchViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = TaskDatabase.get(application).taskDao()
    private val processor = ImageProcessor(application)
    private val sessionStore = BatchSessionStore(application)
    private val _state = MutableStateFlow(BatchUiState())
    val state: StateFlow<BatchUiState> = _state.asStateFlow()
    val history = dao.observeRecent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private var savedOptions: ProcessOptions? = null
    private val pendingImports = mutableListOf<Uri>()

    init {
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { sessionStore.load() }
            if (restored != null) {
                savedOptions = restored.options
                val interrupted = restored.wasProcessing || restored.images.any { it.status == "PROCESSING" }
                val images = restored.images.map { saved ->
                    val wasActive = saved.status == "PROCESSING"
                    ImageEntry(
                        uri = Uri.parse(saved.uri), name = saved.name, sizeBytes = saved.sizeBytes,
                        width = saved.width, height = saved.height, selected = saved.selected,
                        status = BatchResumePolicy.normalizeAfterRestart(saved.status),
                        outputUri = saved.outputUri?.let(Uri::parse),
                        error = if (wasActive) "上次处理被中断；可点击恢复继续。" else saved.error,
                        redactions = saved.redactions,
                        transform = saved.transform
                    )
                }
                _state.value = BatchUiState(
                    images = images,
                    isRestoring = false,
                    canResume = savedOptions != null && images.any { it.selected && it.status != "SUCCEEDED" },
                    statusMessage = when {
                        interrupted -> "检测到上次批处理被中断。已保留完成结果，可恢复未完成图片。"
                        images.isNotEmpty() -> "已恢复 ${images.size} 张图片及其处理设置。"
                        else -> "请选择图片开始处理。"
                    },
                    lastOutputUris = restored.exifCheckedOutputUris.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() },
                    options = restored.options ?: ProcessOptions()
                )
                if (interrupted) persistSnapshot(wasProcessing = false)
            } else {
                _state.value = _state.value.copy(isRestoring = false, statusMessage = "请选择图片开始处理。")
            }
            withContext(Dispatchers.IO) {
                runCatching { dao.markInterruptedAsFailed(System.currentTimeMillis()) }
            }
            if (pendingImports.isNotEmpty() && !_state.value.isProcessing) {
                val queued = pendingImports.toList()
                pendingImports.clear()
                addImages(queued)
            }
        }
    }

    fun addImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_state.value.isRestoring || _state.value.isProcessing) {
            pendingImports.addAll(uris)
            return
        }
        viewModelScope.launch {
            val existing = _state.value.images.map { it.uri.toString() }.toSet()
            val additions = withContext(Dispatchers.IO) {
                uris.distinctBy { it.toString() }.mapNotNull { originalUri ->
                    try {
                        val durableUri = ensureDurableUri(originalUri)
                        if (durableUri.toString() in existing) return@mapNotNull null
                        val name = queryName(durableUri)
                        val size = querySize(durableUri)
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        getApplication<Application>().contentResolver.openInputStream(durableUri)?.use {
                            BitmapFactory.decodeStream(it, null, bounds)
                        }
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
                        else ImageEntry(durableUri, name, size, bounds.outWidth, bounds.outHeight)
                    } catch (_: Exception) { null }
                }
            }
            val merged = (_state.value.images + additions).distinctBy { it.uri.toString() }
            _state.value = _state.value.copy(
                images = merged,
                canResume = savedOptions != null && merged.any { it.selected && it.status != "SUCCEEDED" },
                statusMessage = if (additions.isEmpty()) "没有新增可读取的图片。" else "已导入 ${additions.size} 张图片；队列已保存到本地。"
            )
            runCatching { persistSnapshot(wasProcessing = false) }
                .onFailure { error -> _state.value = _state.value.copy(statusMessage = "图片已导入，但本地队列保存失败：${error.message ?: "存储错误"}") }
        }
    }

    /** If the provider grant is not persistable, copy only the user-selected image into app-private storage. */
    private fun ensureDurableUri(uri: Uri): Uri {
        if (uri.scheme == "file") return uri
        val resolver = getApplication<Application>().contentResolver
        val alreadyPersisted = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        if (alreadyPersisted) return uri
        val persistable = runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        }.getOrDefault(false)
        if (persistable) return uri

        val app = getApplication<Application>()
        val folder = File(app.filesDir, "imports").apply { mkdirs() }
        val declaredSize = querySize(uri)
        val availableBytes = StatFs(folder.absolutePath).availableBytes
        if (declaredSize > 0L && declaredSize > (availableBytes - 16L * 1024L * 1024L).coerceAtLeast(0L)) {
            throw IOException("设备可用空间不足，无法安全暂存这张图片")
        }
        val rawName = queryName(uri).ifBlank { "image" }
        val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(90).ifBlank { "image" }
        val extension = safeName.substringAfterLast('.', "img").take(8)
        val base = safeName.substringBeforeLast('.', safeName).ifBlank { "image" }
        var target = File(folder, "$base.$extension")
        var suffix = 2
        while (target.exists()) {
            target = File(folder, "${base}_$suffix.$extension")
            suffix++
        }
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("无法读取分享来源图片")
            input.use { source -> target.outputStream().buffered().use { sink -> source.copyTo(sink, 64 * 1024) } }
            if (!target.exists() || target.length() == 0L) throw IOException("本地图片暂存失败")
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        return Uri.fromFile(target)
    }

    fun toggleSelected(uri: Uri) {
        val updated = _state.value.images.map {
            if (it.uri == uri) it.copy(selected = !it.selected) else it
        }
        _state.value = _state.value.copy(
            images = updated,
            canResume = savedOptions != null && updated.any { it.selected && it.status != "SUCCEEDED" }
        )
        viewModelScope.launch {
            runCatching { persistSnapshot(wasProcessing = _state.value.isProcessing) }
                .onFailure { error -> _state.value = _state.value.copy(statusMessage = "选择状态保存失败：${error.message ?: "存储错误"}") }
        }
    }

    fun setRedactions(uri: Uri, rects: List<RedactionRect>) {
        _state.value = _state.value.copy(images = _state.value.images.map {
            if (it.uri == uri) it.copy(redactions = rects) else it
        }, statusMessage = "已保存 ${rects.size} 个手动打码区域。")
        viewModelScope.launch {
            runCatching { persistSnapshot(wasProcessing = _state.value.isProcessing) }
                .onFailure { error -> _state.value = _state.value.copy(statusMessage = "打码区域保存失败：${error.message ?: "存储错误"}") }
        }
    }

    fun redactionsFor(uri: Uri): List<RedactionRect> = _state.value.images.firstOrNull { it.uri == uri }?.redactions.orEmpty()

    fun setTransform(uri: Uri, transform: ImageTransform) {
        val safe = transform.normalized()
        _state.value = _state.value.copy(images = _state.value.images.map {
            if (it.uri == uri) it.copy(transform = safe) else it
        }, statusMessage = "已保存图片旋转、翻转与裁剪设置。")
        viewModelScope.launch {
            runCatching { persistSnapshot(wasProcessing = _state.value.isProcessing) }
                .onFailure { error -> _state.value = _state.value.copy(statusMessage = "编辑设置保存失败：${error.message ?: "存储错误"}") }
        }
    }

    fun transformFor(uri: Uri): ImageTransform =
        _state.value.images.firstOrNull { it.uri == uri }?.transform ?: ImageTransform()

    fun updateBatchOptions(options: ProcessOptions, persist: Boolean = false) {
        val safe = options.copy(
            enhancement = options.enhancement.normalized(),
            watermark = options.watermark.normalized()
        )
        savedOptions = safe
        _state.value = _state.value.copy(options = safe)
        if (persist) {
            viewModelScope.launch {
                runCatching { persistSnapshot(wasProcessing = _state.value.isProcessing) }
                    .onFailure { error ->
                        _state.value = _state.value.copy(
                            statusMessage = "批处理参数保存失败：${error.message ?: "存储错误"}"
                        )
                    }
            }
        }
    }

    fun setWatermarkImage(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { ensureDurableUri(uri) }
            }.onSuccess { durable ->
                val next = _state.value.options.copy(
                    watermark = _state.value.options.watermark.copy(imageUri = durable.toString())
                )
                updateBatchOptions(next, persist = true)
                _state.value = _state.value.copy(statusMessage = "水印图片已保存；批量导出时会叠加到新副本。")
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    statusMessage = "无法保存水印图片：${error.message ?: "读取失败"}"
                )
            }
        }
    }

    fun clearWatermarkImage() {
        val next = _state.value.options.copy(watermark = _state.value.options.watermark.copy(imageUri = null))
        updateBatchOptions(next, persist = true)
    }

    fun scanDuplicates() {
        val targets = _state.value.images
        if (targets.isEmpty() || _state.value.isScanning || _state.value.isProcessing) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isScanning = true, statusMessage = "正在计算 SHA-256…")
            val groups = withContext(Dispatchers.IO) {
                val byHash = linkedMapOf<String, MutableList<String>>()
                targets.forEach { image ->
                    try {
                        val stream = getApplication<Application>().contentResolver.openInputStream(image.uri)
                            ?: throw IllegalStateException("Cannot read ${image.name}")
                        val hash = stream.use { Hashing.sha256(it) }
                        byHash.getOrPut(hash) { mutableListOf() }.add(image.name)
                    } catch (_: Exception) { /* unreadable entries are skipped, not deleted */ }
                }
                byHash.values.filter { it.size > 1 }.map { it.toList() }
            }
            _state.value = _state.value.copy(
                isScanning = false,
                duplicateGroups = groups,
                statusMessage = if (groups.isEmpty()) "未发现内容完全相同的图片。" else "发现 ${groups.size} 组精确重复图片；仅标记，不自动删除。"
            )
        }
    }

    fun processSelected(options: ProcessOptions) = runBatch(options, resumeOnly = false)

    fun resumeInterrupted() {
        val options = savedOptions
        if (options == null) {
            _state.value = _state.value.copy(statusMessage = "没有可恢复的批处理参数；请重新设置并开始处理。")
            return
        }
        runBatch(options, resumeOnly = true)
    }

    private fun runBatch(options: ProcessOptions, resumeOnly: Boolean) {
        if (_state.value.isProcessing || _state.value.isRestoring) return
        val targets = _state.value.images.filter { it.selected && (!resumeOnly || it.status != "SUCCEEDED") }
        if (targets.isEmpty()) {
            _state.value = _state.value.copy(statusMessage = if (resumeOnly) "没有尚未完成的选中图片。" else "请至少选择一张图片。")
            return
        }
        savedOptions = options
        viewModelScope.launch {
            val targetUris = targets.map { it.uri }.toSet()
            val initialImages = _state.value.images.map { image ->
                if (image.uri in targetUris) image.copy(status = "QUEUED", error = null, outputUri = null) else image
            }
            val retainedOutputs = if (resumeOnly) _state.value.lastOutputUris else emptyList()
            _state.value = _state.value.copy(
                images = initialImages,
                options = options,
                isProcessing = true, canResume = false,
                progressDone = 0, progressTotal = targets.size,
                statusMessage = if (resumeOnly) "恢复未完成图片；已完成结果不会重复处理。" else "开始批量处理；逐张执行以控制内存。",
                lastOutputUris = retainedOutputs
            )
            var success = 0
            var failed = 0
            var exifVerified = 0
            var exifUnconfirmed = 0
            var fatalError: String? = null
            val outputUris = retainedOutputs.toMutableList()
            try {
                persistSnapshot(wasProcessing = true)
                targets.forEachIndexed { index, image ->
                    val id = UUID.randomUUID().toString()
                    updateImage(image.uri) { it.copy(status = "PROCESSING", error = null) }
                    persistSnapshot(wasProcessing = true)
                    val task = TaskEntity(
                        id = id, sourceUri = image.uri.toString(), sourceName = image.name,
                        sourceHash = null, outputUri = null, status = "PENDING",
                        operation = "BATCH_CONVERT_COMPRESS_PRIVACY", error = null, warning = null,
                        createdAt = System.currentTimeMillis(), finishedAt = null
                    )
                    try {
                        dao.insert(task)
                        dao.setStatus(id, "PROCESSING")
                        val result = withContext(Dispatchers.IO) {
                            processor.process(image.uri, index + 1, options, image.redactions, image.transform)
                        }
                        dao.finish(id, "SUCCEEDED", result.sourceHash, result.outputUri.toString(), null, result.warning, System.currentTimeMillis())
                        success++
                        if (result.exifPrivateTagsCleared) {
                            exifVerified++
                            outputUris += result.outputUri
                        } else {
                            exifUnconfirmed++
                        }
                        updateImage(image.uri) { it.copy(status = "SUCCEEDED", outputUri = result.outputUri, error = result.warning) }
                    } catch (cancelled: CancellationException) {
                        val message = "任务执行被系统暂停；可在应用重新打开后恢复。"
                        runCatching { dao.finish(id, "FAILED", null, null, message, null, System.currentTimeMillis()) }
                        failed++
                        updateImage(image.uri) { it.copy(status = "FAILED", error = message) }
                        withContext(NonCancellable) { persistSnapshot(wasProcessing = false) }
                        throw cancelled
                    } catch (error: Exception) {
                        val message = (error.message ?: error.javaClass.simpleName).take(240)
                        runCatching { dao.finish(id, "FAILED", null, null, message, null, System.currentTimeMillis()) }
                        failed++
                        updateImage(image.uri) { it.copy(status = "FAILED", error = message) }
                    }
                    _state.value = _state.value.copy(
                        progressDone = index + 1,
                        lastOutputUris = outputUris.distinct(),
                        statusMessage = "已处理 ${index + 1}/${targets.size}；成功 $success，失败 $failed。"
                    )
                    persistSnapshot(wasProcessing = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                fatalError = "本地任务状态保存或批处理发生错误：${error.message ?: error.javaClass.simpleName}"
            } finally {
                withContext(NonCancellable) {
                    _state.value = _state.value.copy(
                        isProcessing = false,
                        canResume = _state.value.images.any { it.selected && it.status != "SUCCEEDED" },
                        lastOutputUris = outputUris.distinct(),
                        statusMessage = fatalError ?: "批次结束：输出 $success 张，失败 $failed 张；已知 EXIF 隐私字段复查通过 $exifVerified 张，未确认 $exifUnconfirmed 张。原图未修改。"
                    )
                    val finalSave = runCatching { persistSnapshot(wasProcessing = false) }
                    if (finalSave.isFailure) {
                        _state.value = _state.value.copy(statusMessage = "${_state.value.statusMessage}；警告：最终恢复状态未能写入本地存储。")
                    }
                }
                if (pendingImports.isNotEmpty()) {
                    val queued = pendingImports.toList()
                    pendingImports.clear()
                    addImages(queued)
                }
            }
        }
    }

    private fun updateImage(uri: Uri, transform: (ImageEntry) -> ImageEntry) {
        _state.value = _state.value.copy(images = _state.value.images.map { if (it.uri == uri) transform(it) else it })
    }

    private suspend fun persistSnapshot(wasProcessing: Boolean) {
        val current = _state.value
        val snapshot = StoredBatchSession(
            images = current.images.map { image ->
                StoredImage(
                    uri = image.uri.toString(), name = image.name, sizeBytes = image.sizeBytes,
                    width = image.width, height = image.height, selected = image.selected,
                    status = image.status, outputUri = image.outputUri?.toString(), error = image.error,
                    redactions = image.redactions,
                    transform = image.transform
                )
            },
            options = savedOptions,
            wasProcessing = wasProcessing,
            exifCheckedOutputUris = current.lastOutputUris.map { it.toString() },
            updatedAt = System.currentTimeMillis()
        )
        withContext(Dispatchers.IO) { sessionStore.save(snapshot) }
    }

    private fun queryName(uri: Uri): String {
        if (uri.scheme == "file") return File(uri.path.orEmpty()).name.ifBlank { "image" }
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) {
                val column = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0) return it.getString(column) ?: "image"
            }
        }
        return "image"
    }

    private fun querySize(uri: Uri): Long {
        if (uri.scheme == "file") return File(uri.path.orEmpty()).length()
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                val column = it.getColumnIndex(OpenableColumns.SIZE)
                if (column >= 0 && !it.isNull(column)) return it.getLong(column)
            }
        }
        return 0L
    }
}
