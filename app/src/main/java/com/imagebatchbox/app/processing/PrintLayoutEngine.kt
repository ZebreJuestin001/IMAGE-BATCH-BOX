package com.imagebatchbox.app.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.imagebatchbox.core.PrintLayoutSpec
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class PrintPhotoInfo(
    val uri: Uri,
    val displayName: String,
    val pixelWidth: Int,
    val pixelHeight: Int,
    val dpi: Int,
    val dpiSource: String,
    val widthMm: Double,
    val heightMm: Double
)

data class PrintLayoutRequest(
    val photos: List<PrintPhotoInfo>,
    val paperId: String,
    val photoCopies: List<Int>,
    val customPaperWidthMm: Double?,
    val customPaperHeightMm: Double?,
    val customPaperLabel: String,
    val sizeScalePercent: Int,
    val marginMm: Double,
    val gapMm: Double,
    val cutMarks: Boolean,
    val baseName: String,
    val manualPlacements: List<PrintLayoutSpec.ManualPlacement>? = null
)

data class PrintLayoutResult(
    val uri: Uri,
    val fileName: String,
    val pageCount: Int,
    val totalCopies: Int,
    val bytes: Long,
    val paperLabel: String
)

/**
 * Creates exact-physical-size PDF sheets locally. The core packer uses mm;
 * Android PdfDocument uses points (72 points per inch).
 */
object PrintLayoutEngine {
    private const val DEFAULT_DPI = 300
    private const val MAX_DECODE_PIXELS = 8_000_000L
    private const val MAX_DECODE_EDGE = 3_500
    private const val POINTS_PER_MM = 72.0 / 25.4

    fun inspectPhotos(context: Context, uris: List<Uri>): List<PrintPhotoInfo> {
        val unique = uris.distinct()
        if (unique.isEmpty()) throw IOException("请至少选择一张照片")
        if (unique.size > PrintLayoutSpec.MAX_PHOTOS) {
            throw IOException("一次最多选择 ${PrintLayoutSpec.MAX_PHOTOS} 张照片")
        }
        return unique.map { uri ->
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: throw IOException("无法读取图片：${displayName(resolver, uri)}")
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("图片格式不支持或文件已损坏：${displayName(resolver, uri)}")
            }

            val orientation = readOrientation(context, uri)
            val swapsAxes = orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                orientation == ExifInterface.ORIENTATION_TRANSVERSE ||
                orientation == ExifInterface.ORIENTATION_ROTATE_270
            val width = if (swapsAxes) bounds.outHeight else bounds.outWidth
            val height = if (swapsAxes) bounds.outWidth else bounds.outHeight
            val jfifDpi = readJfifDpi(context, uri)
            val exifDpi = if (jfifDpi == null) readExifDpi(context, uri) else null
            val dpi = jfifDpi ?: exifDpi ?: DEFAULT_DPI
            val dpiSource = when {
                jfifDpi != null -> "JFIF"
                exifDpi != null -> "EXIF"
                else -> "默认估算"
            }
            PrintPhotoInfo(
                uri = uri,
                displayName = displayName(resolver, uri),
                pixelWidth = width,
                pixelHeight = height,
                dpi = dpi,
                dpiSource = dpiSource,
                widthMm = width * 25.4 / dpi,
                heightMm = height * 25.4 / dpi
            )
        }
    }

    fun createLayout(request: PrintLayoutRequest): PrintLayoutSpec.Layout {
        if (request.photos.isEmpty() || request.photos.size > PrintLayoutSpec.MAX_PHOTOS) {
            throw IOException("照片数量必须为 1–${PrintLayoutSpec.MAX_PHOTOS} 张")
        }
        if (request.photoCopies.size != request.photos.size ||
            request.photoCopies.any { it !in 1..PrintLayoutSpec.MAX_COPIES_PER_PHOTO }) {
            throw IOException("每张照片的份数必须分别设置为 1–20")
        }
        if (request.photoCopies.sum() > PrintLayoutSpec.MAX_PLACEMENTS) {
            throw IOException("总排版位置不能超过 ${PrintLayoutSpec.MAX_PLACEMENTS}")
        }
        if (request.sizeScalePercent !in 10..200) {
            throw IOException("打印尺寸比例必须为 10%–200%")
        }
        val scale = request.sizeScalePercent / 100.0
        val photos = request.photos.mapIndexed { index, photo ->
            PrintLayoutSpec.Photo(
                photo.uri.toString(),
                photo.widthMm * scale,
                photo.heightMm * scale,
                request.photoCopies[index]
            )
        }
        val paper = try {
            if (request.paperId == "custom") {
                val width = request.customPaperWidthMm
                    ?: throw IllegalArgumentException("请输入自定义纸张宽度")
                val height = request.customPaperHeightMm
                    ?: throw IllegalArgumentException("请输入自定义纸张高度")
                PrintLayoutSpec.customPaper(request.customPaperLabel, width, height)
            } else {
                PrintLayoutSpec.findPaper(request.paperId)
                    ?: throw IllegalArgumentException("未知纸张规格")
            }
        } catch (error: IllegalArgumentException) {
            throw IOException(error.message ?: "纸张尺寸无效", error)
        }
        val automatic = try {
            PrintLayoutSpec.layout(photos, paper, request.marginMm, request.gapMm)
        } catch (error: IllegalArgumentException) {
            throw IOException(error.message ?: "无法完成照片排版", error)
        }
        val manual = request.manualPlacements ?: return automatic
        return try {
            PrintLayoutSpec.manualLayout(automatic, manual)
        } catch (error: IllegalArgumentException) {
            throw IOException(error.message ?: "手动排版参数无效", error)
        }
    }

    fun exportPdf(context: Context, request: PrintLayoutRequest): PrintLayoutResult {
        val layout = createLayout(request)
        val paper = layout.paper
        val pageWidthPoints = (paper.widthMm * POINTS_PER_MM).roundToInt().coerceAtLeast(1)
        val pageHeightPoints = (paper.heightMm * POINTS_PER_MM).roundToInt().coerceAtLeast(1)
        val safeName = sanitizeBaseName(request.baseName)
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(Date())
        val fileName = "${safeName}_${paper.id}_${timestamp}.pdf"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/ImageBatchBox/PrintLayouts"
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val outputUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法创建 PDF 输出文件")

        val document = PdfDocument()
        try {
            layout.pages.forEach { pagePlan ->
                val pageInfo = PdfDocument.PageInfo.Builder(
                    pageWidthPoints,
                    pageHeightPoints,
                    pagePlan.number
                ).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                try {
                    renderPlacements(
                        context,
                        canvas,
                        pagePlan.placements,
                        request.photos,
                        request.cutMarks
                    )
                } finally {
                    document.finishPage(page)
                }
            }

            resolver.openOutputStream(outputUri, "w")?.use { output ->
                document.writeTo(output)
            } ?: throw IOException("无法写入 PDF 输出流")
        } catch (error: OutOfMemoryError) {
            try { resolver.delete(outputUri, null, null) } catch (_: Exception) { }
            throw IOException("内存不足，PDF 未完成。请减少照片数量或使用较小的原图。", error)
        } catch (error: Exception) {
            try { resolver.delete(outputUri, null, null) } catch (_: Exception) { }
            if (error is IOException) throw error
            throw IOException("PDF 生成失败：${error.message ?: error.javaClass.simpleName}", error)
        } finally {
            document.close()
        }

        try {
            verifyPdf(resolver, outputUri, layout.pages.size)
            val publish = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            if (resolver.update(outputUri, publish, null, null) <= 0) {
                throw IOException("PDF 已生成，但无法发布到下载目录")
            }
        } catch (error: Exception) {
            try { resolver.delete(outputUri, null, null) } catch (_: Exception) { }
            if (error is IOException) throw error
            throw IOException("PDF 校验失败：${error.message ?: error.javaClass.simpleName}", error)
        }

        val bytes = resolver.openFileDescriptor(outputUri, "r")?.use { it.statSize } ?: -1L
        return PrintLayoutResult(
            uri = outputUri,
            fileName = fileName,
            pageCount = layout.pages.size,
            totalCopies = layout.totalCopies,
            bytes = bytes,
            paperLabel = paper.label
        )
    }

    private fun renderPlacements(
        context: Context,
        canvas: Canvas,
        placements: List<PrintLayoutSpec.Placement>,
        photos: List<PrintPhotoInfo>,
        cutMarks: Boolean
    ) {
        val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 0.45f
        }
        var cachedUri: Uri? = null
        var cachedBitmap: Bitmap? = null
        try {
            placements.forEach { placement ->
                val photo = photos[placement.photoIndex]
                if (cachedUri != photo.uri || cachedBitmap == null || cachedBitmap!!.isRecycled) {
                    cachedBitmap?.takeIf { !it.isRecycled }?.recycle()
                    cachedBitmap = decodeOriented(context, photo.uri)
                    cachedUri = photo.uri
                }
                val left = (placement.xMm * POINTS_PER_MM).toFloat()
                val top = (placement.yMm * POINTS_PER_MM).toFloat()
                val right = ((placement.xMm + placement.widthMm) * POINTS_PER_MM).toFloat()
                val bottom = ((placement.yMm + placement.heightMm) * POINTS_PER_MM).toFloat()
                val destination = RectF(left, top, right, bottom)
                val rotation = placement.rotationDegrees
                if (rotation == 0) {
                    canvas.drawBitmap(requireNotNull(cachedBitmap), null, destination, imagePaint)
                } else {
                    val centerX = destination.centerX()
                    val centerY = destination.centerY()
                    val saveCount = canvas.save()
                    canvas.rotate(rotation.toFloat(), centerX, centerY)
                    val sourceFacingRect = if (rotation == 90 || rotation == 270) {
                        RectF(
                            centerX - destination.height() / 2f,
                            centerY - destination.width() / 2f,
                            centerX + destination.height() / 2f,
                            centerY + destination.width() / 2f
                        )
                    } else {
                        destination
                    }
                    canvas.drawBitmap(requireNotNull(cachedBitmap), null, sourceFacingRect, imagePaint)
                    canvas.restoreToCount(saveCount)
                }
                if (cutMarks) drawCutMarks(canvas, destination, markPaint)
            }
        } finally {
            cachedBitmap?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    private fun drawCutMarks(canvas: Canvas, rect: RectF, paint: Paint) {
        val offset = 0.8f
        val length = 2.2f
        // Small corner marks remain separated with the default 3 mm photo gap.
        canvas.drawLine(rect.left - offset - length, rect.top, rect.left - offset, rect.top, paint)
        canvas.drawLine(rect.left, rect.top - offset - length, rect.left, rect.top - offset, paint)
        canvas.drawLine(rect.right + offset, rect.top, rect.right + offset + length, rect.top, paint)
        canvas.drawLine(rect.right, rect.top - offset - length, rect.right, rect.top - offset, paint)
        canvas.drawLine(rect.left - offset - length, rect.bottom, rect.left - offset, rect.bottom, paint)
        canvas.drawLine(rect.left, rect.bottom + offset, rect.left, rect.bottom + offset + length, paint)
        canvas.drawLine(rect.right + offset, rect.bottom, rect.right + offset + length, rect.bottom, paint)
        canvas.drawLine(rect.right, rect.bottom + offset, rect.right, rect.bottom + offset + length, paint)
    }

    private fun decodeOriented(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("无法打开照片：${displayName(resolver, uri)}")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("照片文件已损坏")

        var sample = 1
        while (sample < (1 shl 29)) {
            val width = (bounds.outWidth.toLong() + sample - 1L) / sample
            val height = (bounds.outHeight.toLong() + sample - 1L) / sample
            if (width * height <= MAX_DECODE_PIXELS &&
                max(width, height) <= MAX_DECODE_EDGE.toLong()) break
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
            inMutable = false
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IOException("照片解码失败")
        val oriented = applyOrientation(decoded, readOrientation(context, uri))
        if (oriented !== decoded && !decoded.isRecycled) decoded.recycle()
        return oriented
    }

    private fun applyOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun readOrientation(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun readJfifDpi(context: Context, uri: Uri): Int? = try {
        context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
            readJfifDpiFromStream(input)
        }
    } catch (_: Exception) {
        null
    }

    private fun readJfifDpiFromStream(input: java.io.InputStream): Int? {
        if (input.read() != 0xff || input.read() != 0xd8) return null
        while (true) {
            var prefix = input.read()
            while (prefix != -1 && prefix != 0xff) prefix = input.read()
            if (prefix == -1) return null
            var marker = input.read()
            while (marker == 0xff) marker = input.read()
            if (marker == -1 || marker == 0xda || marker == 0xd9) return null
            if (marker == 0x01 || marker in 0xd0..0xd7) continue
            val high = input.read()
            val low = input.read()
            if (high < 0 || low < 0) return null
            val segmentLength = (high shl 8) or low
            if (segmentLength < 2) return null
            val payloadLength = segmentLength - 2
            if (marker == 0xe0 && payloadLength >= 12) {
                val payload = ByteArray(payloadLength)
                readFully(input, payload)
                val isJfif = payload[0] == 0x4a.toByte() &&
                    payload[1] == 0x46.toByte() &&
                    payload[2] == 0x49.toByte() &&
                    payload[3] == 0x46.toByte() &&
                    payload[4] == 0x00.toByte()
                if (isJfif) {
                    val units = payload[7].toInt() and 0xff
                    val x = ((payload[8].toInt() and 0xff) shl 8) or (payload[9].toInt() and 0xff)
                    val y = ((payload[10].toInt() and 0xff) shl 8) or (payload[11].toInt() and 0xff)
                    if (x <= 0 || y <= 0) return null
                    val average = (x + y) / 2.0
                    val dpi = when (units) {
                        1 -> average
                        2 -> average * 2.54
                        else -> return null
                    }.roundToInt()
                    return dpi.takeIf { it in 72..1200 }
                }
            } else {
                skipFully(input, payloadLength)
            }
        }
    }
    private fun readExifDpi(context: Context, uri: Uri): Int? = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val exif = ExifInterface(input)
            val x = exif.getAttributeDouble(ExifInterface.TAG_X_RESOLUTION, 0.0)
            val y = exif.getAttributeDouble(ExifInterface.TAG_Y_RESOLUTION, 0.0)
            val unit = exif.getAttributeInt(ExifInterface.TAG_RESOLUTION_UNIT, 2)
            if (x <= 0.0 || y <= 0.0) return@use null
            val average = (x + y) / 2.0
            val dpi = when (unit) {
                2 -> average
                3 -> average * 2.54
                else -> return@use null
            }.roundToInt()
            dpi.takeIf { it in 72..1200 }
        }
    } catch (_: Exception) {
        null
    }

    private fun readFully(input: java.io.InputStream, bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            val read = input.read(bytes, offset, bytes.size - offset)
            if (read < 0) throw IOException("JPEG density segment is truncated")
            offset += read
        }
    }

    private fun skipFully(input: java.io.InputStream, count: Int) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining.toLong()).toInt()
            if (skipped > 0) {
                remaining -= skipped
            } else {
                if (input.read() < 0) throw IOException("JPEG segment is truncated")
                remaining--
            }
        }
    }

    private fun displayName(resolver: android.content.ContentResolver, uri: Uri): String {
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Photo"
        } catch (_: Exception) {
            uri.lastPathSegment?.substringAfterLast('/') ?: "Photo"
        }
    }

    private fun verifyPdf(resolver: android.content.ContentResolver, uri: Uri, expectedPages: Int) {
        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: throw IOException("无法重新打开 PDF 进行校验")
        descriptor.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount != expectedPages) {
                    throw IOException("PDF 页数校验失败：预期 $expectedPages 页，实际 ${renderer.pageCount} 页")
                }
                for (index in 0 until renderer.pageCount) {
                    val page = renderer.openPage(index)
                    try {
                        if (page.width <= 0 || page.height <= 0) {
                            throw IOException("PDF 第 ${index + 1} 页尺寸无效")
                        }
                    } finally {
                        page.close()
                    }
                }
            }
        }
    }

    private fun sanitizeBaseName(value: String): String {
        val safe = value.trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('.', '_', '-')
            .take(48)
        return safe.ifBlank { "ID_Photo_Print" }
    }
}
