package com.imagebatchbox.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import com.imagebatchbox.core.PixelMath
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ImageFilter(val label: String) {
    NONE("原图"),
    GRAYSCALE("黑白"),
    SEPIA("棕褐"),
    VINTAGE("复古"),
    COOL("冷调"),
    WARM("暖调")
}

data class ImageEnhancement(
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val temperature: Int = 0,
    val filter: ImageFilter = ImageFilter.NONE,
    val sharpen: Int = 0,
    val denoise: Int = 0
) {
    fun normalized() = copy(
        brightness = PixelMath.clampAdjustment(brightness),
        contrast = PixelMath.clampAdjustment(contrast),
        saturation = PixelMath.clampAdjustment(saturation),
        temperature = PixelMath.clampAdjustment(temperature),
        sharpen = PixelMath.clampStrength(sharpen),
        denoise = PixelMath.clampStrength(denoise)
    )

    fun isDefault(): Boolean {
        val safe = normalized()
        return safe.brightness == 0 && safe.contrast == 0 && safe.saturation == 0 &&
            safe.temperature == 0 && safe.filter == ImageFilter.NONE &&
            safe.sharpen == 0 && safe.denoise == 0
    }
}

data class WatermarkOptions(
    val text: String = "",
    val imageUri: String? = null,
    val opacityPercent: Int = 42,
    val scalePercent: Int = 24,
    val tiled: Boolean = false
) {
    fun normalized() = copy(
        text = text.trim().take(80),
        imageUri = imageUri?.takeIf { it.isNotBlank() },
        opacityPercent = opacityPercent.coerceIn(5, 100),
        scalePercent = scalePercent.coerceIn(5, 60)
    )

    fun isEnabled(): Boolean {
        val safe = normalized()
        return safe.text.isNotBlank() || safe.imageUri != null
    }
}

/**
 * In-place row-buffer image enhancement. It avoids a second full-size pixel array:
 * tone operations use one scanline; neighborhood operations use three scanlines.
 */
object ImageEnhancementEngine {
    fun apply(source: Bitmap, settings: ImageEnhancement): Bitmap {
        val options = settings.normalized()
        if (options.isDefault()) return source
        val target = mutableBitmap(source)
        if (options.brightness != 0 || options.contrast != 0 || options.saturation != 0 ||
            options.temperature != 0 || options.filter != ImageFilter.NONE
        ) {
            applyTone(target, options)
        }
        if (options.sharpen > 0 || options.denoise > 0) {
            applyNeighborhood(target, options.sharpen, options.denoise)
        }
        return target
    }

    private fun applyTone(bitmap: Bitmap, options: ImageEnhancement) {
        val width = bitmap.width
        val row = IntArray(width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in row.indices) {
                row[x] = PixelMath.adjustArgb(
                    row[x], options.brightness, options.contrast, options.saturation,
                    options.temperature, options.filter.name
                )
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
    }

    /** A three-row ring buffer keeps neighborhood filters bounded to O(width) extra memory. */
    private fun applyNeighborhood(bitmap: Bitmap, sharpen: Int, denoise: Int) {
        val width = bitmap.width
        val height = bitmap.height
        val previous = IntArray(width)
        val current = IntArray(width)
        val next = IntArray(width)
        val output = IntArray(width)

        bitmap.getPixels(previous, 0, width, 0, 0, width, 1)
        System.arraycopy(previous, 0, current, 0, width)
        if (height > 1) bitmap.getPixels(next, 0, width, 0, 1, width, 1)
        else System.arraycopy(current, 0, next, 0, width)

        var prev = previous
        var curr = current
        var following = next
        var out = output
        for (y in 0 until height) {
            for (x in 0 until width) {
                val center = curr[x]
                val left = curr[max(0, x - 1)]
                val right = curr[min(width - 1, x + 1)]
                val up = prev[x]
                val down = following[x]
                val originalA = (center ushr 24) and 0xff
                var r = (center ushr 16) and 0xff
                var g = (center ushr 8) and 0xff
                var b = center and 0xff

                if (denoise > 0) {
                    var sumR = 0
                    var sumG = 0
                    var sumB = 0
                    var count = 0
                    for (dy in -1..1) {
                        val row = when (dy) {
                            -1 -> prev
                            0 -> curr
                            else -> following
                        }
                        for (dx in -1..1) {
                            val pixel = row[(x + dx).coerceIn(0, width - 1)]
                            sumR += (pixel ushr 16) and 0xff
                            sumG += (pixel ushr 8) and 0xff
                            sumB += pixel and 0xff
                            count++
                        }
                    }
                    val amount = denoise.coerceIn(0, 100) / 100.0 * 0.55
                    r = (r * (1.0 - amount) + (sumR.toDouble() / count) * amount).roundToInt()
                    g = (g * (1.0 - amount) + (sumG.toDouble() / count) * amount).roundToInt()
                    b = (b * (1.0 - amount) + (sumB.toDouble() / count) * amount).roundToInt()
                }

                if (sharpen > 0) {
                    val amount = sharpen.coerceIn(0, 100) / 100.0 * 0.35
                    val lapR = 4 * r - (((left ushr 16) and 0xff) + ((right ushr 16) and 0xff) +
                        ((up ushr 16) and 0xff) + ((down ushr 16) and 0xff))
                    val lapG = 4 * g - (((left ushr 8) and 0xff) + ((right ushr 8) and 0xff) +
                        ((up ushr 8) and 0xff) + ((down ushr 8) and 0xff))
                    val lapB = 4 * b - ((left and 0xff) + (right and 0xff) + (up and 0xff) + (down and 0xff))
                    r = (r + lapR * amount).roundToInt()
                    g = (g + lapG * amount).roundToInt()
                    b = (b + lapB * amount).roundToInt()
                }
                out[x] = (originalA shl 24) or
                    (r.coerceIn(0, 255) shl 16) or
                    (g.coerceIn(0, 255) shl 8) or
                    b.coerceIn(0, 255)
            }
            bitmap.setPixels(out, 0, width, 0, y, width, 1)

            val recycled = prev
            prev = curr
            curr = following
            following = recycled
            if (y + 2 < height) bitmap.getPixels(following, 0, width, 0, y + 2, width, 1)
            else System.arraycopy(curr, 0, following, 0, width)
        }
    }

    fun applyWatermark(context: Context, source: Bitmap, settings: WatermarkOptions): Bitmap {
        val options = settings.normalized()
        if (!options.isEnabled()) return source
        val target = mutableBitmap(source)
        val canvas = Canvas(target)
        val alpha = (options.opacityPercent * 255 / 100).coerceIn(1, 255)

        options.imageUri?.let { rawUri ->
            val overlay = decodeOverlay(context, Uri.parse(rawUri))
            try {
                val maxWidth = min(
                    target.width.toFloat(),
                    max(1f, (target.width * options.scalePercent / 100f).coerceAtMost(640f))
                )
                val factor = min(1f, maxWidth / overlay.width.toFloat())
                val width = max(1, (overlay.width * factor).roundToInt())
                val height = max(1, (overlay.height * factor).roundToInt())
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
                if (options.tiled) {
                    val stepX = max(1, (width * 1.7f).roundToInt())
                    val stepY = max(1, (height * 1.8f).roundToInt())
                    var y = 0
                    while (y < target.height) {
                        var x = 0
                        while (x < target.width) {
                            canvas.drawBitmap(overlay, null, RectF(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()), paint)
                            x += stepX
                        }
                        y += stepY
                    }
                } else {
                    val margin = max(12f, target.width * 0.025f)
                    val left = (target.width - width - margin).coerceAtLeast(0f)
                    val top = (target.height - height - margin).coerceAtLeast(0f)
                    canvas.drawBitmap(overlay, null, RectF(left, top, left + width, top + height), paint)
                }
            } finally {
                if (!overlay.isRecycled) overlay.recycle()
            }
        }

        if (options.text.isNotBlank()) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                this.alpha = alpha
                textSize = (min(target.width, target.height) * 0.038f).coerceIn(18f, 76f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setShadowLayer(2.5f, 1.5f, 1.5f, Color.BLACK)
            }
            val text = options.text
            val textWidth = paint.measureText(text)
            if (options.tiled) {
                val stepX = max(180f, textWidth * 1.7f)
                val stepY = max(100f, paint.textSize * 3.2f)
                var y = paint.textSize
                while (y < target.height) {
                    var x = 0f
                    while (x < target.width) {
                        canvas.drawText(text, x, y, paint)
                        x += stepX
                    }
                    y += stepY
                }
            } else {
                val margin = max(16f, target.width * 0.03f)
                canvas.drawText(text, (target.width - textWidth - margin).coerceAtLeast(0f),
                    (target.height - margin).coerceAtLeast(paint.textSize), paint)
            }
        }
        return target
    }

    private fun decodeOverlay(context: Context, uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("无法读取水印图片")
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > 640 && sample < (1 shl 20)) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("水印图片解码失败")
    }

    private fun mutableBitmap(source: Bitmap): Bitmap {
        if (source.isMutable) return source
        return source.copy(Bitmap.Config.ARGB_8888, true)
            ?: throw IOException("无法创建可编辑图像缓冲区")
    }
}
