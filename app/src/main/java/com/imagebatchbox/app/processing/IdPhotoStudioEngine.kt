package com.imagebatchbox.app.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.imagebatchbox.core.IdPhotoSpec
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

data class IdPhotoVariant(
    val id: String,
    val label: String,
    val widthMm: Double,
    val heightMm: Double
)

data class IdPhotoExportRequest(
    val variants: List<IdPhotoVariant>,
    val dpi: Int,
    val centerX: Double,
    val centerY: Double,
    val zoom: Double,
    val sampledColor: Int?,
    val replacementColor: Int,
    val tolerance: Int,
    val feather: Int,
    val baseName: String
)

data class IdPhotoOutput(
    val uri: Uri,
    val fileName: String,
    val width: Int,
    val height: Int,
    val dpi: Int,
    val label: String
)

data class IdPhotoBatchResult(
    val outputs: List<IdPhotoOutput>,
    val zipUri: Uri,
    val zipBytes: Long,
    val processedSourceWidth: Int,
    val processedSourceHeight: Int,
    val backgroundReplaced: Boolean
)

/**
 * Offline ID-photo export. It uses an edge-connected sampled-color replacement,
 * not semantic/person segmentation; the UI explicitly describes that limitation.
 */
object IdPhotoStudioEngine {
    private const val MAX_DECODE_PIXELS = 1_200_000L
    private const val MAX_DECODE_EDGE = 1_600
    private const val MAX_VARIANTS = 6

    fun loadPreview(context: Context, uri: Uri): Bitmap? = try {
        decodeOriented(context, uri)
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun exportBatch(
        context: Context,
        sourceUri: Uri,
        request: IdPhotoExportRequest
    ): IdPhotoBatchResult {
        if (request.variants.isEmpty() || request.variants.size > MAX_VARIANTS) {
            throw IOException("请选择 1–6 个证件照规格")
        }
        if (request.dpi !in 72..1200) throw IOException("DPI 必须在 72–1200 之间")
        if (request.tolerance !in 8..140 || request.feather !in 0..50) {
            throw IOException("背景容差参数超出范围")
        }

        val resolver = context.contentResolver
        val createdUris = mutableListOf<Uri>()
        var source: Bitmap? = null
        try {
            val decodedSource = decodeOriented(context, sourceUri)
            source = decodedSource
            val safeBaseName = sanitizeBaseName(request.baseName)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(Date())
            val outputBase = "${safeBaseName}_$timestamp"
            val outputs = mutableListOf<IdPhotoOutput>()

            request.variants.forEachIndexed { index, variant ->
                val pixels = try {
                    IdPhotoSpec.toPixels(variant.widthMm, variant.heightMm, request.dpi)
                } catch (error: IllegalArgumentException) {
                    throw IOException("${variant.label}：${error.message}", error)
                }
                val crop = try {
                    IdPhotoSpec.crop(
                        decodedSource.width,
                        decodedSource.height,
                        pixels.width.toDouble() / pixels.height,
                        request.centerX,
                        request.centerY,
                        request.zoom
                    )
                } catch (error: IllegalArgumentException) {
                    throw IOException("裁剪参数无效：${error.message}", error)
                }
                val left = floor(crop.left * decodedSource.width).toInt().coerceIn(0, decodedSource.width - 1)
                val top = floor(crop.top * decodedSource.height).toInt().coerceIn(0, decodedSource.height - 1)
                val right = ceil(crop.right * decodedSource.width).toInt().coerceIn(left + 1, decodedSource.width)
                val bottom = ceil(crop.bottom * decodedSource.height).toInt().coerceIn(top + 1, decodedSource.height)

                val cropBitmap = Bitmap.createBitmap(decodedSource, left, top, right - left, bottom - top)
                var working = if (cropBitmap === decodedSource) {
                    cropBitmap.copy(Bitmap.Config.ARGB_8888, false)
                        ?: throw IOException("无法创建证件照裁剪副本")
                } else cropBitmap
                try {
                    if (request.sampledColor != null) {
                        val replaced = replaceConnectedBackground(
                            working,
                            request.sampledColor,
                            request.replacementColor,
                            request.tolerance,
                            request.feather
                        )
                        if (replaced !== working && !working.isRecycled) working.recycle()
                        working = replaced
                    }

                    if (working.width != pixels.width || working.height != pixels.height) {
                        val resized = Bitmap.createScaledBitmap(
                            working,
                            pixels.width,
                            pixels.height,
                            true
                        )
                        if (resized !== working && !working.isRecycled) working.recycle()
                        working = resized
                    }

                    val fileName = "${outputBase}_${variant.id}_${pixels.width}x${pixels.height}_${request.dpi}dpi.jpg"
                    val imageUri = saveJpeg(resolver, working, fileName, request.dpi)
                    createdUris += imageUri
                    outputs += IdPhotoOutput(
                        imageUri,
                        fileName,
                        pixels.width,
                        pixels.height,
                        request.dpi,
                        variant.label
                    )
                } finally {
                    if (!working.isRecycled) working.recycle()
                }
            }

            val zipName = "${outputBase}_${request.dpi}dpi.zip"
            val zipValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, zipName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/ImageBatchBox/IDPhoto"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val zipUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, zipValues)
                ?: throw IOException("无法创建证件照 ZIP")
            createdUris += zipUri
            resolver.openOutputStream(zipUri, "w")?.use { rawOutput ->
                ZipOutputStream(BufferedOutputStream(rawOutput)).use { zip ->
                    outputs.forEach { output ->
                        zip.putNextEntry(ZipEntry(output.fileName))
                        resolver.openInputStream(output.uri)?.use { input ->
                            input.copyTo(zip, 32 * 1024)
                        } ?: throw IOException("无法读取导出的证件照")
                        zip.closeEntry()
                    }
                }
            } ?: throw IOException("无法打开证件照 ZIP 输出流")

            verifyZip(resolver, zipUri, outputs.size)
            createdUris.forEach { uri ->
                val publish = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                if (resolver.update(uri, publish, null, null) <= 0) {
                    throw IOException("无法发布证件照输出文件")
                }
            }
            val zipBytes = resolver.openFileDescriptor(zipUri, "r")?.use { it.statSize } ?: -1L
            return IdPhotoBatchResult(
                outputs = outputs,
                zipUri = zipUri,
                zipBytes = zipBytes,
                processedSourceWidth = decodedSource.width,
                processedSourceHeight = decodedSource.height,
                backgroundReplaced = request.sampledColor != null
            )
        } catch (error: OutOfMemoryError) {
            createdUris.forEach { try { resolver.delete(it, null, null) } catch (_: Exception) { } }
            throw IOException("内存不足，证件照未完成导出。请使用较小的原图或减少规格数量。", error)
        } catch (error: Exception) {
            createdUris.forEach { try { resolver.delete(it, null, null) } catch (_: Exception) { } }
            if (error is IOException) throw error
            throw IOException("证件照制作失败：${error.message ?: error.javaClass.simpleName}", error)
        } finally {
            source?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    private fun decodeOriented(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("无法打开所选图片")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("图片格式不支持或文件已损坏")
        }
        val orientation = try {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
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
        } ?: throw IOException("图片解码失败，请尝试 JPEG 或 PNG 格式")
        val oriented = applyOrientation(decoded, orientation)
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

    /**
     * Replaces only background-colored pixels connected to the crop boundary.
     * This is a simple color flood-fill, not AI portrait segmentation.
     */
    private fun replaceConnectedBackground(
        source: Bitmap,
        sampledColor: Int,
        replacementColor: Int,
        tolerance: Int,
        feather: Int
    ): Bitmap {
        val width = source.width
        val height = source.height
        val countLong = width.toLong() * height
        if (countLong <= 0L || countLong > MAX_DECODE_PIXELS) {
            throw IOException("背景替换图片像素超过安全上限")
        }
        val count = countLong.toInt()
        val pixels = IntArray(count)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val visited = ByteArray(count)
        val queue = IntArray(count)
        val outer = tolerance + feather
        val outerSquared = outer.toLong() * outer
        var tail = 0

        fun trySeed(index: Int) {
            if (visited[index].toInt() != 0) return
            if (colorDistanceSquared(pixels[index], sampledColor) <= outerSquared) {
                visited[index] = 1
                queue[tail++] = index
            } else {
                visited[index] = 2
            }
        }

        for (x in 0 until width) {
            trySeed(x)
            if (height > 1) trySeed((height - 1) * width + x)
        }
        for (y in 1 until height - 1) {
            trySeed(y * width)
            if (width > 1) trySeed(y * width + width - 1)
        }
        if (tail == 0) {
            throw IOException("所选裁剪范围内没有与取样颜色相近的边缘背景，请重新取样或调整裁剪位置")
        }

        var head = 0
        while (head < tail) {
            val index = queue[head++]
            val x = index % width
            val y = index / width
            if (x > 0) trySeed(index - 1)
            if (x + 1 < width) trySeed(index + 1)
            if (y > 0) trySeed(index - width)
            if (y + 1 < height) trySeed(index + width)
        }

        val toleranceSquared = tolerance.toLong() * tolerance
        for (position in 0 until tail) {
            val index = queue[position]
            val distance = sqrt(colorDistanceSquared(pixels[index], sampledColor).toDouble())
            val strength = if (feather <= 0 || distance <= tolerance) {
                1.0
            } else {
                ((outer - distance) / feather.toDouble()).coerceIn(0.0, 1.0)
            }
            if (strength <= 0.0) continue
            pixels[index] = blendToColor(pixels[index], replacementColor, strength)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun colorDistanceSquared(first: Int, second: Int): Long {
        val red = Color.red(first) - Color.red(second)
        val green = Color.green(first) - Color.green(second)
        val blue = Color.blue(first) - Color.blue(second)
        return red.toLong() * red + green.toLong() * green + blue.toLong() * blue
    }

    private fun blendToColor(source: Int, replacement: Int, strength: Double): Int {
        fun channel(from: Int, to: Int): Int =
            (from + (to - from) * strength).toInt().coerceIn(0, 255)
        return Color.argb(
            255,
            channel(Color.red(source), Color.red(replacement)),
            channel(Color.green(source), Color.green(replacement)),
            channel(Color.blue(source), Color.blue(replacement))
        )
    }

    private fun saveJpeg(
        resolver: android.content.ContentResolver,
        source: Bitmap,
        requestedName: String,
        dpi: Int
    ): Uri {
        val fileName = uniqueImageName(resolver, requestedName)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/ImageBatchBox/IDPhoto"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法创建证件照文件")
        try {
            var opaque: Bitmap? = null
            val jpegBitmap = if (source.hasAlpha()) {
                Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also {
                    opaque = it
                    Canvas(it).apply {
                        drawColor(Color.WHITE)
                        drawBitmap(source, 0f, 0f, null)
                    }
                }
            } else source
            try {
                resolver.openOutputStream(uri, "w")?.use { raw ->
                    JfifDpiOutputStream(raw, dpi).use { output ->
                        if (!jpegBitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)) {
                            throw IOException("JPEG 编码失败")
                        }
                    }
                } ?: throw IOException("无法打开证件照输出流")
            } finally {
                opaque?.takeIf { !it.isRecycled }?.recycle()
            }
            verifyJpeg(resolver, uri, source.width, source.height, dpi)
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    private fun verifyJpeg(
        resolver: android.content.ContentResolver,
        uri: Uri,
        expectedWidth: Int,
        expectedHeight: Int,
        expectedDpi: Int
    ) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("无法重新读取证件照")
        if (bounds.outWidth != expectedWidth || bounds.outHeight != expectedHeight) {
            throw IOException("证件照尺寸验证失败")
        }
        val header = ByteArray(18)
        var offset = 0
        resolver.openInputStream(uri)?.use { input ->
            while (offset < header.size) {
                val read = input.read(header, offset, header.size - offset)
                if (read < 0) break
                offset += read
            }
        } ?: throw IOException("无法验证 JPEG DPI 元数据")
        val densityX = ((header[14].toInt() and 0xff) shl 8) or (header[15].toInt() and 0xff)
        val densityY = ((header[16].toInt() and 0xff) shl 8) or (header[17].toInt() and 0xff)
        if (offset < 18 || header[0] != 0xff.toByte() || header[1] != 0xd8.toByte()
            || header[2] != 0xff.toByte() || header[3] != 0xe0.toByte()
            || header[4] != 0x00.toByte() || header[5] != 0x10.toByte()
            || header[6] != 0x4a.toByte() || header[7] != 0x46.toByte()
            || header[8] != 0x49.toByte() || header[9] != 0x46.toByte()
            || header[10] != 0x00.toByte() || header[11] != 0x01.toByte()
            || header[13] != 0x01.toByte()
            || densityX != expectedDpi || densityY != expectedDpi) {
            throw IOException("JPEG DPI 元数据验证失败")
        }
    }

    private fun verifyZip(
        resolver: android.content.ContentResolver,
        uri: Uri,
        expectedEntries: Int
    ) {
        var entries = 0
        val buffer = ByteArray(8192)
        resolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) entries++
                    while (zip.read(buffer) != -1) { /* Drain each entry. */ }
                    zip.closeEntry()
                }
            }
        } ?: throw IOException("无法重新打开证件照 ZIP")
        if (entries != expectedEntries) throw IOException("证件照 ZIP 条目数量验证失败")
    }

    private fun uniqueImageName(
        resolver: android.content.ContentResolver,
        requested: String
    ): String {
        val relativePath = Environment.DIRECTORY_PICTURES + "/ImageBatchBox/IDPhoto"
        val base = requested.substringBeforeLast('.', requested)
        val extension = requested.substringAfterLast('.', "jpg")
        var candidate = requested
        var suffix = 2
        while (true) {
            val exists = resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                "${MediaStore.Images.Media.DISPLAY_NAME} = ? AND ${MediaStore.Images.Media.RELATIVE_PATH} = ?",
                arrayOf(candidate, relativePath),
                null
            )?.use { it.moveToFirst() } ?: false
            if (!exists) return candidate
            candidate = "${base}_$suffix.$extension"
            suffix++
            if (suffix > 10_000) throw IOException("无法生成唯一文件名")
        }
    }

    private fun sanitizeBaseName(value: String): String {
        val safe = value.trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('.', '_', '-')
            .take(48)
        return safe.ifBlank { "ImageBatchBox_IDPhoto" }
    }

    /** Rewrites an encoder JFIF APP0 density in place, or inserts one after JPEG SOI. */
    private class JfifDpiOutputStream(
        private val target: OutputStream,
        dpi: Int
    ) : OutputStream() {
        private val segment = IdPhotoSpec.jfifApp0Segment(dpi)
        private val prefix = ByteArrayOutputStream(20)
        private val dpiHigh = (dpi ushr 8).toByte()
        private val dpiLow = (dpi and 0xff).toByte()
        private var initialized = false

        override fun write(value: Int) {
            if (initialized) {
                target.write(value)
                return
            }
            prefix.write(value)
            if (prefix.size() >= 20) flushPrefix()
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            if (length <= 0) return
            if (initialized) {
                target.write(buffer, offset, length)
                return
            }
            val needed = 20 - prefix.size()
            val take = minOf(needed, length)
            prefix.write(buffer, offset, take)
            if (prefix.size() >= 20) {
                flushPrefix()
                if (length > take) target.write(buffer, offset + take, length - take)
            }
        }

        private fun flushPrefix() {
            if (initialized) return
            val bytes = prefix.toByteArray()
            if (bytes.size < 2 || bytes[0] != 0xff.toByte() || bytes[1] != 0xd8.toByte()) {
                throw IOException("JPEG encoder did not start with a valid SOI marker")
            }
            val hasJfifApp0 = bytes.size >= 20 &&
                bytes[2] == 0xff.toByte() && bytes[3] == 0xe0.toByte() &&
                bytes[4] == 0x00.toByte() && bytes[5] == 0x10.toByte() &&
                bytes[6] == 0x4a.toByte() && bytes[7] == 0x46.toByte() &&
                bytes[8] == 0x49.toByte() && bytes[9] == 0x46.toByte() &&
                bytes[10] == 0x00.toByte()
            if (hasJfifApp0) {
                bytes[13] = 0x01.toByte()
                bytes[14] = dpiHigh
                bytes[15] = dpiLow
                bytes[16] = dpiHigh
                bytes[17] = dpiLow
                target.write(bytes)
            } else {
                target.write(bytes, 0, 2)
                target.write(segment)
                if (bytes.size > 2) target.write(bytes, 2, bytes.size - 2)
            }
            initialized = true
        }

        override fun flush() {
            if (initialized) target.flush()
        }

        override fun close() {
            if (!initialized) flushPrefix()
            target.close()
        }
    }
}
