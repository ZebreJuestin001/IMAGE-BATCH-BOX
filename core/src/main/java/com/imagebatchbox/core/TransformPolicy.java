package com.imagebatchbox.core;

/** Pure geometry guards shared by the Android editor and dependency-free tests. */
public final class TransformPolicy {
    private static final float MIN_CROP_EDGE = 0.05f;

    private TransformPolicy() {}

    /** Normalizes any angle to the nearest supported quarter turn. */
    public static int normalizeRotation(int degrees) {
        int normalized = ((degrees % 360) + 360) % 360;
        return ((normalized + 45) / 90 * 90) % 360;
    }

    /** Orders and clamps a normalized crop rectangle to the unit image bounds. */
    public static float[] normalizeCrop(float left, float top, float right, float bottom) {
        if (!Float.isFinite(left) || !Float.isFinite(top) ||
                !Float.isFinite(right) || !Float.isFinite(bottom)) {
            return new float[] {0f, 0f, 0f, 0f};
        }
        float l = clamp(left);
        float t = clamp(top);
        float r = clamp(right);
        float b = clamp(bottom);
        return new float[] {Math.min(l, r), Math.min(t, b), Math.max(l, r), Math.max(t, b)};
    }

    /** Rejects empty, tiny, NaN, or infinite crop regions. */
    public static boolean isUsableCrop(float left, float top, float right, float bottom) {
        if (!Float.isFinite(left) || !Float.isFinite(top) ||
                !Float.isFinite(right) || !Float.isFinite(bottom)) return false;
        float[] rect = normalizeCrop(left, top, right, bottom);
        return rect[2] - rect[0] >= MIN_CROP_EDGE && rect[3] - rect[1] >= MIN_CROP_EDGE;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
