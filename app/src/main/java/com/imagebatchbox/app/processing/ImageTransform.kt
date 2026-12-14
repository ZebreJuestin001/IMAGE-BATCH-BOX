package com.imagebatchbox.app.processing

import com.imagebatchbox.core.TransformPolicy

/** Normalized crop bounds relative to the visually oriented and user-transformed image. */
data class ImageCrop(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun normalized(): ImageCrop {
        val rect = TransformPolicy.normalizeCrop(left, top, right, bottom)
        return ImageCrop(rect[0], rect[1], rect[2], rect[3])
    }

    fun isUsable(): Boolean =
        TransformPolicy.isUsableCrop(left, top, right, bottom)
}

/** Non-destructive per-image edits, persisted with the batch session until export. */
data class ImageTransform(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val crop: ImageCrop? = null
) {
    fun normalized(): ImageTransform = copy(
        rotationDegrees = TransformPolicy.normalizeRotation(rotationDegrees),
        crop = crop?.normalized()?.takeIf { it.isUsable() }
    )

    fun hasChanges(): Boolean =
        rotationDegrees != 0 || flipHorizontal || flipVertical || crop != null
}
