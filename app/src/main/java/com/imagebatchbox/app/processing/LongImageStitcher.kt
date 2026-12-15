package com.imagebatchbox.app.processing

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.imagebatchbox.core.StitchLayout
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

enum class StitchDirection(val label: String) { VERTICAL("纵向长图"), HORIZONTAL("横向长图") }
data class StitchResult(val uri: Uri, val width: Int, val height: Int, val bytes: Long)

/** Sequential, sampled decoding keeps only the final canvas and one source bitmap in memory. */
object LongImageStitcher {
    private const val MAX_INPUTS = 30
    private const val MAX_CROSS_AXIS = 1600
    private const val MAX_DECODE_EDGE = 1800
    private const val MAX_OUTPUT_LONG_SIDE = 12000

    private data class SourceInfo(val width: Int, val height: Int, val orientation: Int) {
        fun layoutSize(): StitchLayout.Size {
            val swapsAxes = orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                orientation == ExifInterface.ORIENTATION_TRANSVERSE ||
                orientation == ExifInterface.ORIENTATION_ROTATE_270
            return if (swapsAxes) StitchLayout.Size(height, width) else StitchLayout.Size(width, height)
        }
    }

    fun stitchAndSave(context: Context, inputUris: List<Uri>, direction: StitchDirection,
                      spacingPx: Int, backgroundColor: Int): StitchResult {
        val uris = inputUris.distinct()
        if (uris.size !in 2..MAX_INPUTS) throw IOException("请选择 2–$MAX_INPUTS 张图片")
        val resolver = context.contentResolver
        val sources = uris.map { readSourceInfo(resolver, it) }
        val maxHeap = Runtime.getRuntime().maxMemory().coerceAtLeast(64L * 1024L * 1024L)
        val maxOutputPixels = (maxHeap / 128L).coerceIn(1_000_000L, 4_000_000L)
        val plan = try {
            StitchLayout.create(
                sources.map { it.layoutSize() },
                if (direction == StitchDirection.VERTICAL) StitchLayout.Direction.VERTICAL else StitchLayout.Direction.HORIZONTAL,
                spacingPx.coerceIn(0, 160), MAX_CROSS_AXIS, MAX_OUTPUT_LONG_SIDE, maxOutputPixels
            )
        } catch (error: IllegalArgumentException) {
            throw IOException(error.message ?: "拼接尺寸超出安全范围", error)
        }

        var output: Bitmap? = null
        try {
            val stitchedBitmap = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
            output = stitchedBitmap
            val canvas = Canvas(stitchedBitmap)
            canvas.drawColor(backgroundColor)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            for (index in uris.indices) {
                val source = sources[index]
                val target = plan.destinations[index]
                var decoded: Bitmap? = null
                var oriented: Bitmap? = null
                try {
                    val rawBitmap = decodeSampled(resolver, uris[index], MAX_DECODE_EDGE)
                    decoded = rawBitmap
                    val renderBitmap = applyOrientation(rawBitmap, source.orientation)
                    oriented = renderBitmap
                    if (renderBitmap !== rawBitmap) {
                        rawBitmap.recycle()
                        decoded = null
                    }
                    val destination = RectF(target.left.toFloat(), target.top.toFloat(),
                        (target.left + target.width).toFloat(), (target.top + target.height).toFloat())
                    canvas.drawBitmap(renderBitmap, null, destination, paint)
                } finally {
                    oriented?.takeIf { !it.isRecycled }?.recycle()
                    decoded?.takeIf { !it.isRecycled }?.recycle()
                }
            }
            return writeToMediaStore(resolver, stitchedBitmap, plan.width, plan.height)
        } catch (error: OutOfMemoryError) {
            throw IOException("设备可用内存不足，已取消拼接；请减少图片数量或尺寸。", error)
        } catch (error: Exception) {
            if (error is IOException) throw error
            throw IOException("长图拼接失败：${error.message ?: error.javaClass.simpleName}", error)
        } finally {
            output?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    private fun readSourceInfo(resolver: ContentResolver, uri: Uri): SourceInfo {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("无法打开图片：$uri")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("图片格式不支持或文件已损坏：$uri")
        val orientation = try {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }
        return SourceInfo(bounds.outWidth, bounds.outHeight, orientation)
    }

    private fun decodeSampled(resolver: ContentResolver, uri: Uri, maxEdge: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("无法读取图片尺寸")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("图片尺寸无效")
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxEdge && sample < (1 shl 29)) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
            inScaled = false
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("图片解码失败")
    }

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

    private fun writeToMediaStore(resolver: ContentResolver, bitmap: Bitmap, width: Int, height: Int): StitchResult {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ImageBatchBox_Long_$timestamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ImageBatchBox/Composed")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val outputUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法创建长图文件")
        try {
            resolver.openOutputStream(outputUri, "w")?.use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)) throw IOException("JPEG 编码失败")
            } ?: throw IOException("无法打开长图输出流")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(outputUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: throw IOException("无法验证导出的长图")
            if (bounds.outWidth != width || bounds.outHeight != height) throw IOException("导出尺寸验证失败")
            val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            if (resolver.update(outputUri, ready, null, null) <= 0) throw IOException("无法完成长图保存")
            val bytes = resolver.openFileDescriptor(outputUri, "r")?.use { it.statSize } ?: -1L
            return StitchResult(outputUri, width, height, bytes)
        } catch (error: Exception) {
            resolver.delete(outputUri, null, null)
            if (error is IOException) throw error
            throw IOException("保存长图失败：${error.message ?: error.javaClass.simpleName}", error)
        }
    }
}
