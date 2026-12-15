package com.imagebatchbox.app.data

import android.content.Context
import android.util.AtomicFile
import com.imagebatchbox.app.processing.ImageCrop
import com.imagebatchbox.app.processing.ImageEnhancement
import com.imagebatchbox.app.processing.ImageFilter
import com.imagebatchbox.app.processing.ImageTransform
import com.imagebatchbox.app.processing.WatermarkOptions
import com.imagebatchbox.app.processing.OutputFormat
import com.imagebatchbox.app.processing.ProcessOptions
import com.imagebatchbox.app.processing.RedactionRect
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Durable, atomic snapshot of the user's current batch. It contains URI references and
 * processing metadata only; it never stores image pixels or OCR text. */
data class StoredImage(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val selected: Boolean,
    val status: String = "QUEUED",
    val outputUri: String? = null,
    val error: String? = null,
    val redactions: List<RedactionRect> = emptyList(),
    val transform: ImageTransform = ImageTransform()
)

data class StoredBatchSession(
    val images: List<StoredImage>,
    val options: ProcessOptions?,
    val wasProcessing: Boolean,
    val exifCheckedOutputUris: List<String>,
    val updatedAt: Long
)

class BatchSessionStore(context: Context) {
    private val atomicFile = AtomicFile(File(context.filesDir, "batch_session.json"))

    @Synchronized
    @Throws(IOException::class)
    fun save(session: StoredBatchSession) {
        val root = JSONObject()
        root.put("version", 1)
        root.put("wasProcessing", session.wasProcessing)
        root.put("updatedAt", session.updatedAt)
        root.put("exifCheckedOutputUris", JSONArray(session.exifCheckedOutputUris))
        root.put("options", session.options?.let(::optionsToJson) ?: JSONObject.NULL)
        val items = JSONArray()
        session.images.forEach { image ->
            val item = JSONObject()
                .put("uri", image.uri)
                .put("name", image.name)
                .put("sizeBytes", image.sizeBytes)
                .put("width", image.width)
                .put("height", image.height)
                .put("selected", image.selected)
                .put("status", image.status)
                .put("outputUri", image.outputUri ?: JSONObject.NULL)
                .put("error", image.error ?: JSONObject.NULL)
            val rects = JSONArray()
            image.redactions.forEach { r ->
                rects.put(JSONArray().put(r.left.toDouble()).put(r.top.toDouble()).put(r.right.toDouble()).put(r.bottom.toDouble()))
            }
            item.put("redactions", rects)
            val crop = image.transform.crop?.let { c ->
                JSONArray().put(c.left.toDouble()).put(c.top.toDouble())
                    .put(c.right.toDouble()).put(c.bottom.toDouble())
            } ?: JSONObject.NULL
            item.put("transform", JSONObject()
                .put("rotationDegrees", image.transform.rotationDegrees)
                .put("flipHorizontal", image.transform.flipHorizontal)
                .put("flipVertical", image.transform.flipVertical)
                .put("crop", crop))
            items.put(item)
        }
        root.put("images", items)

        var stream: java.io.FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(root.toString().toByteArray(Charsets.UTF_8))
            stream.fd.sync()
            atomicFile.finishWrite(stream)
        } catch (error: Exception) {
            stream?.let { atomicFile.failWrite(it) }
            if (error is IOException) throw error
            throw IOException("Unable to save batch session", error)
        }
    }

    @Synchronized
    fun load(): StoredBatchSession? {
        if (!atomicFile.baseFile.exists()) return null
        return try {
            atomicFile.openRead().bufferedReader(Charsets.UTF_8).use { reader ->
                val root = JSONObject(reader.readText())
                if (root.optInt("version", 0) != 1) return null
                val images = mutableListOf<StoredImage>()
                val items = root.optJSONArray("images") ?: JSONArray()
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val uri = item.optString("uri").takeIf { it.isNotBlank() } ?: continue
                    val rects = mutableListOf<RedactionRect>()
                    val rectArray = item.optJSONArray("redactions") ?: JSONArray()
                    for (j in 0 until rectArray.length()) {
                        val rect = rectArray.optJSONArray(j) ?: continue
                        if (rect.length() == 4) rects += RedactionRect(
                            rect.optDouble(0).toFloat(), rect.optDouble(1).toFloat(),
                            rect.optDouble(2).toFloat(), rect.optDouble(3).toFloat()
                        ).normalized()
                    }
                    images += StoredImage(
                        uri = uri,
                        name = item.optString("name", "image"),
                        sizeBytes = item.optLong("sizeBytes", 0L),
                        width = item.optInt("width", 0),
                        height = item.optInt("height", 0),
                        selected = item.optBoolean("selected", true),
                        status = item.optString("status", "QUEUED"),
                        outputUri = item.optString("outputUri").takeIf { it.isNotBlank() && it != "null" },
                        error = item.optString("error").takeIf { it.isNotBlank() && it != "null" },
                        redactions = rects,
                        transform = transformFromJson(item.optJSONObject("transform"))
                    )
                }
                val outputs = mutableListOf<String>()
                val outputArray = root.optJSONArray("exifCheckedOutputUris") ?: JSONArray()
                for (i in 0 until outputArray.length()) outputArray.optString(i).takeIf { it.isNotBlank() }?.let(outputs::add)
                val optionsJson = root.optJSONObject("options")
                StoredBatchSession(
                    images = images,
                    options = optionsJson?.let(::optionsFromJson),
                    wasProcessing = root.optBoolean("wasProcessing", false),
                    exifCheckedOutputUris = outputs,
                    updatedAt = root.optLong("updatedAt", 0L)
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun clear() {
        atomicFile.delete()
    }

    private fun transformFromJson(json: JSONObject?): ImageTransform {
        if (json == null) return ImageTransform()
        val cropArray = json.optJSONArray("crop")
        val crop = if (cropArray != null && cropArray.length() == 4) {
            ImageCrop(
                cropArray.optDouble(0).toFloat(),
                cropArray.optDouble(1).toFloat(),
                cropArray.optDouble(2).toFloat(),
                cropArray.optDouble(3).toFloat()
            ).normalized().takeIf { it.isUsable() }
        } else null
        return ImageTransform(
            rotationDegrees = json.optInt("rotationDegrees", 0),
            flipHorizontal = json.optBoolean("flipHorizontal", false),
            flipVertical = json.optBoolean("flipVertical", false),
            crop = crop
        ).normalized()
    }

    private fun optionsToJson(options: ProcessOptions): JSONObject = JSONObject()
        .put("quality", options.quality)
        .put("maxDimension", options.maxDimension)
        .put("targetBytes", options.targetBytes)
        .put("format", options.format.name)
        .put("nameTemplate", options.nameTemplate)
        .put("stripMetadata", options.stripMetadata)
        .put("enhancement", JSONObject()
            .put("brightness", options.enhancement.brightness)
            .put("contrast", options.enhancement.contrast)
            .put("saturation", options.enhancement.saturation)
            .put("temperature", options.enhancement.temperature)
            .put("filter", options.enhancement.filter.name)
            .put("sharpen", options.enhancement.sharpen)
            .put("denoise", options.enhancement.denoise))
        .put("watermark", JSONObject()
            .put("text", options.watermark.text)
            .put("imageUri", options.watermark.imageUri ?: JSONObject.NULL)
            .put("opacityPercent", options.watermark.opacityPercent)
            .put("scalePercent", options.watermark.scalePercent)
            .put("tiled", options.watermark.tiled))

    private fun optionsFromJson(json: JSONObject): ProcessOptions {
        val format = runCatching { OutputFormat.valueOf(json.optString("format", "JPEG")) }.getOrDefault(OutputFormat.JPEG)
        val enhancementJson = json.optJSONObject("enhancement")
        val filter = runCatching {
            ImageFilter.valueOf(enhancementJson?.optString("filter", "NONE") ?: "NONE")
        }.getOrDefault(ImageFilter.NONE)
        val watermarkJson = json.optJSONObject("watermark")
        return ProcessOptions(
            quality = json.optInt("quality", 85).coerceIn(35, 100),
            maxDimension = json.optInt("maxDimension", 2048).coerceIn(320, 4096),
            targetBytes = json.optLong("targetBytes", 0L).coerceAtLeast(0L),
            format = format,
            nameTemplate = json.optString("nameTemplate", "{name}_processed_{index}").take(100),
            stripMetadata = json.optBoolean("stripMetadata", true),
            enhancement = ImageEnhancement(
                brightness = enhancementJson?.optInt("brightness", 0) ?: 0,
                contrast = enhancementJson?.optInt("contrast", 0) ?: 0,
                saturation = enhancementJson?.optInt("saturation", 0) ?: 0,
                temperature = enhancementJson?.optInt("temperature", 0) ?: 0,
                filter = filter,
                sharpen = enhancementJson?.optInt("sharpen", 0) ?: 0,
                denoise = enhancementJson?.optInt("denoise", 0) ?: 0
            ).normalized(),
            watermark = WatermarkOptions(
                text = watermarkJson?.optString("text", "").orEmpty(),
                imageUri = watermarkJson?.optString("imageUri")?.takeIf { !it.isNullOrBlank() && it != "null" },
                opacityPercent = watermarkJson?.optInt("opacityPercent", 42) ?: 42,
                scalePercent = watermarkJson?.optInt("scalePercent", 24) ?: 24,
                tiled = watermarkJson?.optBoolean("tiled", false) ?: false
            ).normalized()
        )
    }
}
