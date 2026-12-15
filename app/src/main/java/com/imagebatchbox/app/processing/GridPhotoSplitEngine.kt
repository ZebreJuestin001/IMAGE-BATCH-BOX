package com.imagebatchbox.app.processing

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.imagebatchbox.core.GridSplitLayout
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.max

data class GridSplitResult(
    val tileUris: List<Uri>,
    val zipUri: Uri,
    val rows: Int,
    val columns: Int,
    val processedWidth: Int,
    val processedHeight: Int,
    val zipBytes: Long
)

/** Offline, memory-bounded grid splitting with pending MediaStore writes and ZIP verification. */
object GridPhotoSplitEngine {
    private const val MAX_DECODE_EDGE = 6000
    private const val MAX_PREVIEW_PIXELS = 1_200_000L
    private const val MAX_TILE_COUNT = 64

    fun loadPreview(context: Context, uri: Uri): Bitmap? = try {
        decodeOriented(
            context.contentResolver,
            uri,
            maxPixels = MAX_PREVIEW_PIXELS,
            maxEdge = 1400
        )
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun splitAndSave(
        context: Context,
        sourceUri: Uri,
        rows: Int,
        columns: Int,
        requestedBaseName: String
    ): GridSplitResult {
        val resolver = context.contentResolver
        val heap = Runtime.getRuntime().maxMemory().coerceAtLeast(48L * 1024L * 1024L)
        val decodePixelBudget = (heap / 16L).coerceIn(2_000_000L, 16_000_000L)
        val source = try {
            decodeOriented(resolver, sourceUri, decodePixelBudget, MAX_DECODE_EDGE)
        } catch (error: OutOfMemoryError) {
            throw IOException("图片过大，设备内存不足以读取。请先缩小图片再试。", error)
        }
        val createdUris = mutableListOf<Uri>()

        try {
            val plan = try {
                GridSplitLayout.create(source.width, source.height, rows, columns)
            } catch (error: IllegalArgumentException) {
                throw IOException(error.message ?: "网格参数无效", error)
            }
            if (plan.tileCount() > MAX_TILE_COUNT) throw IOException("切片数量超过安全上限")

            val safeBaseName = sanitizeBaseName(requestedBaseName)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(Date())
            val outputBase = "${safeBaseName}_$timestamp"
            val tileNames = plan.tiles.map { tile ->
                "${outputBase}_r${(tile.row + 1).padded}_c${(tile.column + 1).padded}.png"
            }

            plan.tiles.forEachIndexed { index, tile ->
                val tileBitmap = Bitmap.createBitmap(source, tile.left, tile.top, tile.width, tile.height)
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, tileNames[index])
                        put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ImageBatchBox/Split")
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val tileUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("无法创建第 ${index + 1} 张切片")
                    createdUris += tileUri
                    resolver.openOutputStream(tileUri, "w")?.use { output ->
                        if (!tileBitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                            throw IOException("第 ${index + 1} 张切片编码失败")
                        }
                    } ?: throw IOException("无法打开第 ${index + 1} 张切片输出流")
                    verifyPng(resolver, tileUri, tile.width, tile.height)
                } finally {
                    if (!tileBitmap.isRecycled) tileBitmap.recycle()
                }
            }

            val zipValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${outputBase}.zip")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ImageBatchBox/Split")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val zipUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, zipValues)
                ?: throw IOException("无法创建 ZIP 压缩包")
            createdUris += zipUri

            resolver.openOutputStream(zipUri, "w")?.use { rawOutput ->
                ZipOutputStream(BufferedOutputStream(rawOutput)).use { zip ->
                    plan.tiles.forEachIndexed { index, _ ->
                        zip.putNextEntry(ZipEntry(tileNames[index]))
                        resolver.openInputStream(createdUris[index])?.use { input ->
                            input.copyTo(zip, 32 * 1024)
                        } ?: throw IOException("无法读取第 ${index + 1} 张切片以打包 ZIP")
                        zip.closeEntry()
                    }
                }
            } ?: throw IOException("无法打开 ZIP 输出流")

            verifyZip(resolver, zipUri, plan.tileCount())
            createdUris.forEach { uri ->
                val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                if (resolver.update(uri, publish, null, null) <= 0) {
                    throw IOException("无法发布已生成的文件")
                }
            }
            val zipBytes = resolver.openFileDescriptor(zipUri, "r")?.use { it.statSize } ?: -1L
            return GridSplitResult(
                tileUris = createdUris.dropLast(1).toList(),
                zipUri = zipUri,
                rows = rows,
                columns = columns,
                processedWidth = source.width,
                processedHeight = source.height,
                zipBytes = zipBytes
            )
        } catch (error: OutOfMemoryError) {
            createdUris.forEach { try { resolver.delete(it, null, null) } catch (_: Exception) { } }
            throw IOException("内存不足，切片未保存。请使用较小图片或减少网格数量。", error)
        } catch (error: Exception) {
            createdUris.forEach { try { resolver.delete(it, null, null) } catch (_: Exception) { } }
            if (error is IOException) throw error
            throw IOException("图片分割失败：${error.message ?: error.javaClass.simpleName}", error)
        } finally {
            if (!source.isRecycled) source.recycle()
        }
    }

    private fun decodeOriented(
        resolver: ContentResolver,
        uri: Uri,
        maxPixels: Long,
        maxEdge: Int
    ): Bitmap {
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
            val sampledWidth = (bounds.outWidth.toLong() + sample - 1L) / sample
            val sampledHeight = (bounds.outHeight.toLong() + sample - 1L) / sample
            if (sampledWidth * sampledHeight <= maxPixels &&
                max(sampledWidth, sampledHeight) <= maxEdge.toLong()) break
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
            inMutable = false
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("图片解码失败；请尝试 JPEG 或 PNG 格式")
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

    private fun verifyPng(resolver: ContentResolver, uri: Uri, expectedWidth: Int, expectedHeight: Int) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("无法验证导出的切片")
        if (bounds.outWidth != expectedWidth || bounds.outHeight != expectedHeight) {
            throw IOException("切片尺寸验证失败")
        }
    }

    private fun verifyZip(resolver: ContentResolver, uri: Uri, expectedEntries: Int) {
        var entries = 0
        val buffer = ByteArray(8192)
        resolver.openInputStream(uri)?.use { rawInput ->
            ZipInputStream(BufferedInputStream(rawInput)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) entries++
                    while (zip.read(buffer) != -1) { /* Drain and validate each entry stream. */ }
                    zip.closeEntry()
                }
            }
        } ?: throw IOException("无法重新打开 ZIP 文件进行验证")
        if (entries != expectedEntries) throw IOException("ZIP 文件验证失败：切片数量不匹配")
    }

    private fun sanitizeBaseName(value: String): String {
        val sanitized = value.trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('.', '_', '-')
            .take(48)
        return sanitized.ifBlank { "ImageBatchBox_Split" }
    }
}

private val Int.padded: String
    get() = String.format(Locale.ROOT, "%02d", this)
