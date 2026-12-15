package com.imagebatchbox.app.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.imagebatchbox.core.Hashing
import com.imagebatchbox.core.BitmapBudget
import com.imagebatchbox.core.NameTemplate
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.ceil


enum class OutputFormat(val extension: String, val mimeType: String) {
    JPEG("jpg", "image/jpeg"), PNG("png", "image/png"), WEBP("webp", "image/webp")
}

data class RedactionRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun normalized(): RedactionRect = RedactionRect(
        min(left, right).coerceIn(0f, 1f), min(top, bottom).coerceIn(0f, 1f),
        max(left, right).coerceIn(0f, 1f), max(top, bottom).coerceIn(0f, 1f)
    )
}

data class ProcessOptions(
    val quality: Int = 85,
    val maxDimension: Int = 2048,
    val targetBytes: Long = 0,
    val format: OutputFormat = OutputFormat.JPEG,
    val nameTemplate: String = "{name}_processed_{index}",
    val stripMetadata: Boolean = true,
    val enhancement: ImageEnhancement = ImageEnhancement(),
    val watermark: WatermarkOptions = WatermarkOptions()
)

data class ProcessResult(
    val outputUri: Uri,
    val outputName: String,
    val sourceHash: String,
    val outputBytes: Long,
    val width: Int,
    val height: Int,
    val exifPrivateTagsCleared: Boolean,
    val warning: String? = null
)

/**
 * Sequential, single-image-at-a-time processor. The original content URI is read-only;
 * output is always written as a new MediaStore item.
 */
class ImageProcessor(private val context: Context) {
    private val resolver = context.contentResolver

    fun displayName(uri: Uri): String {
        if (uri.scheme == "file") return java.io.File(uri.path.orEmpty()).name.ifBlank { "image" }
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index) ?: "image"
            }
        }
        return "image"
    }

    fun sha256(uri: Uri): String {
        val stream = resolver.openInputStream(uri) ?: throw IOException("Cannot open source image")
        return stream.use { Hashing.sha256(it) }
    }

    fun process(
        uri: Uri,
        index: Int,
        options: ProcessOptions,
        redactions: List<RedactionRect> = emptyList(),
        transform: ImageTransform = ImageTransform()
    ): ProcessResult {
        val sourceName = displayName(uri)
        val sourceHash = sha256(uri)
        val orientation = readOrientation(uri)
        val requestedDimension = options.maxDimension.coerceIn(320, 4096)
        val effectiveDimension = effectiveMaxDimension(requestedDimension)
        var working: Bitmap? = null
        try {
            val decoded = decodeSampled(uri, effectiveDimension)
            working = decoded

            val oriented = applyOrientation(decoded, orientation)
            if (oriented !== decoded) decoded.recycle()
            working = oriented

            val safeTransform = transform.normalized()
            if (transform.crop != null && safeTransform.crop == null) {
                throw IOException("裁剪区域无效：请重新框选至少 5% 宽高的区域")
            }
            val transformed = applyUserTransform(oriented, safeTransform)
            if (transformed !== oriented) oriented.recycle()
            working = transformed

            val enhanced = ImageEnhancementEngine.apply(transformed, options.enhancement)
            if (enhanced !== transformed) transformed.recycle()
            working = enhanced

            val watermarked = ImageEnhancementEngine.applyWatermark(context, enhanced, options.watermark)
            if (watermarked !== enhanced) enhanced.recycle()
            working = watermarked

            if (redactions.isNotEmpty()) {
                val redacted = applyRedactions(watermarked, redactions)
                if (redacted !== watermarked) watermarked.recycle()
                working = redacted
            }

            val redactionApplied = working ?: throw IOException("Image processing produced no bitmap")
            val cropped = applyCrop(redactionApplied, safeTransform.crop)
            if (cropped !== redactionApplied) redactionApplied.recycle()
            working = cropped

            val scaled = scaleToMax(cropped, effectiveDimension)
            if (scaled !== cropped) cropped.recycle()
            working = scaled

            val currentBitmap = working ?: throw IOException("Image processing produced no bitmap")
            val encoded = encodeToTarget(
                currentBitmap,
                options.format,
                options.quality.coerceIn(35, 100),
                options.targetBytes.coerceAtLeast(0)
            )
            if (encoded.bitmap !== currentBitmap) currentBitmap.recycle()
            working = encoded.bitmap

            val baseName = sourceName.substringBeforeLast('.', sourceName).ifBlank { "image" }
            val variables = NameTemplate.variables(
                baseName, index, LocalDate.now().toString(), encoded.bitmap.width,
                encoded.bitmap.height, options.format.extension, sourceHash
            )
            val requestedName = NameTemplate.render(options.nameTemplate, variables) + ".${options.format.extension}"
            val outputName = uniqueOutputName(requestedName)
            val outputUri = writeToMediaStore(outputName, options.format, encoded.bytes)
            if (!verifyOutputReadable(outputUri)) {
                resolver.delete(outputUri, null, null)
                throw IOException("Output verification failed; exported file could not be decoded")
            }
            val exifPrivateTagsCleared = if (options.stripMetadata) verifyPrivateMetadataRemoved(outputUri) else false
            val warnings = mutableListOf<String>()
            if (effectiveDimension < requestedDimension) {
                warnings += "已按设备内存预算将最长边限制为 ${effectiveDimension}px（请求 ${requestedDimension}px）。"
            }
            if (options.targetBytes > 0 && encoded.bytes.size.toLong() > options.targetBytes) {
                warnings += "目标大小未达到；实际 ${encoded.bytes.size} bytes，已优先保证可解码质量。"
            }
            if (options.stripMetadata && !exifPrivateTagsCleared) {
                warnings += "输出已重新编码，但 EXIF 隐私字段复查未能确认完全清除，请勿将此结果视为隐私认证。"
            }
            val warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" ")
            return ProcessResult(
                outputUri, outputName, sourceHash, encoded.bytes.size.toLong(),
                encoded.bitmap.width, encoded.bitmap.height, exifPrivateTagsCleared, warning
            )
        } finally {
            working?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    /** Bound the main working bitmap to a conservative fraction of the app heap. */
    private fun effectiveMaxDimension(requested: Int): Int =
        BitmapBudget.effectiveMaxDimension(Runtime.getRuntime().maxMemory(), requested)

    private fun decodeSampled(uri: Uri, maxDimension: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: throw IOException("Cannot open image stream")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported or damaged image")
        var sample = 1
        val safeTarget = maxDimension.coerceIn(320, 3072)
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > safeTarget && sample < (1 shl 29)) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
            inScaled = false
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Image decode failed")
    }

    private fun readOrientation(uri: Uri): Int = try {
        resolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }

    private fun applyOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun scaleToMax(source: Bitmap, maxDimension: Int): Bitmap {
        val largest = max(source.width, source.height)
        if (largest <= maxDimension) return source
        val ratio = maxDimension.toFloat() / largest.toFloat()
        val width = max(1, (source.width * ratio).toInt())
        val height = max(1, (source.height * ratio).toInt())
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun applyUserTransform(source: Bitmap, transform: ImageTransform): Bitmap {
        if (transform.rotationDegrees == 0 && !transform.flipHorizontal && !transform.flipVertical) return source
        val matrix = Matrix().apply {
            setRotate(transform.rotationDegrees.toFloat())
            postScale(
                if (transform.flipHorizontal) -1f else 1f,
                if (transform.flipVertical) -1f else 1f
            )
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /** Crop is applied after redaction so saved redaction coordinates remain in editor space. */
    private fun applyCrop(source: Bitmap, crop: ImageCrop?): Bitmap {
        if (crop == null) return source
        val rect = crop.normalized()
        if (!rect.isUsable()) throw IOException("裁剪区域过小或无效")
        val left = (rect.left * source.width).toInt().coerceIn(0, source.width - 1)
        val top = (rect.top * source.height).toInt().coerceIn(0, source.height - 1)
        val right = ceil(rect.right * source.width).toInt().coerceIn(left + 1, source.width)
        val bottom = ceil(rect.bottom * source.height).toInt().coerceIn(top + 1, source.height)
        if (left == 0 && top == 0 && right == source.width && bottom == source.height) return source
        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    private fun applyRedactions(source: Bitmap, rects: List<RedactionRect>): Bitmap {
        // Decoded working bitmaps are mutable; redact in place to avoid a second full-size copy.
        val result = if (source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        rects.map { it.normalized() }.forEach { rect ->
            if (rect.right - rect.left > 0.002f && rect.bottom - rect.top > 0.002f) {
                canvas.drawRect(
                    rect.left * result.width,
                    rect.top * result.height,
                    rect.right * result.width,
                    rect.bottom * result.height,
                    paint
                )
            }
        }
        return result
    }

    private data class Encoded(val bitmap: Bitmap, val bytes: ByteArray)

    private fun encodeToTarget(
        source: Bitmap,
        format: OutputFormat,
        initialQuality: Int,
        targetBytes: Long
    ): Encoded {
        var bitmap = source
        var quality = initialQuality
        var bytes = encode(bitmap, format, quality)
        if (targetBytes <= 0) return Encoded(bitmap, bytes)

        if (format != OutputFormat.PNG) {
            while (bytes.size.toLong() > targetBytes && quality > 35) {
                quality = (quality - 10).coerceAtLeast(35)
                bytes = encode(bitmap, format, quality)
            }
        }
        var attempts = 0
        while (bytes.size.toLong() > targetBytes && max(bitmap.width, bitmap.height) > 640 && attempts < 8) {
            val reduced = Bitmap.createScaledBitmap(
                bitmap,
                max(1, (bitmap.width * 0.88f).toInt()),
                max(1, (bitmap.height * 0.88f).toInt()),
                true
            )
            if (bitmap !== source) bitmap.recycle()
            bitmap = reduced
            bytes = encode(bitmap, format, quality)
            attempts++
        }
        return Encoded(bitmap, bytes)
    }

    private fun encode(bitmap: Bitmap, format: OutputFormat, quality: Int): ByteArray {
        val stream = ByteArrayOutputStream()
        val targetBitmap: Bitmap
        val recycleTarget: Boolean
        if (format == OutputFormat.JPEG && bitmap.hasAlpha()) {
            targetBitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            Canvas(targetBitmap).apply {
                drawColor(Color.WHITE)
                drawBitmap(bitmap, 0f, 0f, null)
            }
            recycleTarget = true
        } else {
            targetBitmap = bitmap
            recycleTarget = false
        }
        val compressFormat = when (format) {
            OutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            OutputFormat.PNG -> Bitmap.CompressFormat.PNG
            OutputFormat.WEBP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        }
        val success = targetBitmap.compress(compressFormat, quality, stream)
        if (recycleTarget) targetBitmap.recycle()
        if (!success) throw IOException("Image encoder failed")
        return stream.toByteArray()
    }

    private fun writeToMediaStore(name: String, format: OutputFormat, bytes: ByteArray): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ImageBatchBox/Processed")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val outputUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create output media item")
        try {
            resolver.openOutputStream(outputUri, "w")?.use { it.write(bytes) }
                ?: throw IOException("Unable to open output stream")
            val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            val updated = resolver.update(outputUri, ready, null, null)
            if (updated <= 0) throw IOException("Unable to finalize exported media item")
            return outputUri
        } catch (error: Exception) {
            resolver.delete(outputUri, null, null)
            throw error
        }
    }

    private fun uniqueOutputName(requested: String): String {
        val relativePath = Environment.DIRECTORY_PICTURES + "/ImageBatchBox/Processed"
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
            if (suffix > 10_000) throw IOException("Unable to find a unique output filename")
        }
    }

    private fun verifyOutputReadable(uri: Uri): Boolean = try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        options.outWidth > 0 && options.outHeight > 0
    } catch (_: Exception) { false }

    private fun verifyPrivateMetadataRemoved(uri: Uri): Boolean = try {
        resolver.openInputStream(uri)?.use { input ->
            val exif = ExifInterface(input)
            val privateTags = listOf(
                "GPSLatitude", "GPSLongitude", "GPSLatitudeRef", "GPSLongitudeRef", "GPSAltitude",
                "GPSAltitudeRef", "GPSDateStamp", "GPSTimeStamp", "GPSProcessingMethod", "GPSAreaInformation",
                "Make", "Model", "BodySerialNumber", "CameraOwnerName", "LensSerialNumber",
                "LensMake", "LensModel", "DateTime", "DateTimeOriginal", "DateTimeDigitized",
                "OffsetTime", "OffsetTimeOriginal", "OffsetTimeDigitized", "SubSecTimeOriginal",
                "Software", "ImageDescription", "UserComment", "Artist", "Copyright", "HostComputer",
                "ImageUniqueID", "XPTitle", "XPComment", "XPAuthor", "XPKeywords", "XPSubject"
            )
            privateTags.all { exif.getAttribute(it).isNullOrBlank() }
        } ?: false
    } catch (_: Exception) {
        // Conservative: if the metadata parser cannot verify the output, do not claim it is clean.
        false
    }
}
