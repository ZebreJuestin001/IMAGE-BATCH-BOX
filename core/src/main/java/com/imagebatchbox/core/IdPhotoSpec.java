package com.imagebatchbox.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Physical ID-photo presets, print pixel sizing and normalized crop geometry. */
public final class IdPhotoSpec {
    public static final long MAX_OUTPUT_PIXELS = 5_000_000L;
    public static final int MAX_OUTPUT_EDGE = 4_000;
    public static final int MIN_DPI = 72;
    public static final int MAX_DPI = 1_200;

    public static final class Preset {
        public final String id;
        public final String label;
        public final double widthMm;
        public final double heightMm;

        private Preset(String id, String label, double widthMm, double heightMm) {
            this.id = id;
            this.label = label;
            this.widthMm = widthMm;
            this.heightMm = heightMm;
        }

        public double aspectRatio() { return widthMm / heightMm; }
    }

    public static final class PixelSize {
        public final int width;
        public final int height;
        public final int dpi;

        private PixelSize(int width, int height, int dpi) {
            this.width = width;
            this.height = height;
            this.dpi = dpi;
        }

        public long pixelCount() { return (long) width * height; }
    }

    public static final class Crop {
        public final double left;
        public final double top;
        public final double right;
        public final double bottom;

        private Crop(double left, double top, double right, double bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public double width() { return right - left; }
        public double height() { return bottom - top; }
    }

    private static final List<Preset> PRESETS = Collections.unmodifiableList(Arrays.asList(
            new Preset("cn_1_inch", "中国一寸", 25.0, 35.0),
            new Preset("cn_2_inch", "中国二寸", 35.0, 49.0),
            new Preset("jp_passport", "日本护照参考", 35.0, 45.0),
            new Preset("jp_resume", "日本履历书参考", 30.0, 40.0),
            new Preset("us_passport", "美国护照参考", 51.0, 51.0)
    ));

    private IdPhotoSpec() {}

    public static List<Preset> presets() { return PRESETS; }

    public static Preset findPreset(String id) {
        for (Preset preset : PRESETS) {
            if (preset.id.equals(id)) return preset;
        }
        return null;
    }

    public static PixelSize toPixels(double widthMm, double heightMm, int dpi) {
        if (!Double.isFinite(widthMm) || !Double.isFinite(heightMm)
                || widthMm < 10.0 || heightMm < 10.0
                || widthMm > 100.0 || heightMm > 100.0) {
            throw new IllegalArgumentException("Physical dimensions must be between 10 and 100 mm");
        }
        if (dpi < MIN_DPI || dpi > MAX_DPI) {
            throw new IllegalArgumentException("DPI must be between 72 and 1200");
        }
        int width = (int) Math.round(widthMm * dpi / 25.4);
        int height = (int) Math.round(heightMm * dpi / 25.4);
        if (width <= 0 || height <= 0 || width > MAX_OUTPUT_EDGE || height > MAX_OUTPUT_EDGE
                || (long) width * height > MAX_OUTPUT_PIXELS) {
            throw new IllegalArgumentException("Requested print size exceeds the safe output pixel budget");
        }
        return new PixelSize(width, height, dpi);
    }

    /** Computes a centered aspect-ratio crop; center coordinates are normalized 0..1. */
    public static Crop centerCrop(int sourceWidth, int sourceHeight, double targetAspect) {
        return crop(sourceWidth, sourceHeight, targetAspect, 0.5, 0.5, 1.0);
    }

    /** Computes a movable, zoomable aspect-ratio crop without leaving the source bounds. */
    public static Crop crop(
            int sourceWidth, int sourceHeight, double targetAspect,
            double centerX, double centerY, double zoom
    ) {
        if (sourceWidth <= 0 || sourceHeight <= 0
                || !Double.isFinite(targetAspect) || targetAspect <= 0.0
                || !Double.isFinite(centerX) || !Double.isFinite(centerY)
                || !Double.isFinite(zoom) || zoom < 1.0 || zoom > 3.0) {
            throw new IllegalArgumentException("Invalid source dimensions or crop controls");
        }
        double sourceAspect = (double) sourceWidth / sourceHeight;
        double cropWidth = 1.0;
        double cropHeight = 1.0;
        if (sourceAspect > targetAspect) {
            cropWidth = targetAspect / sourceAspect;
        } else if (sourceAspect < targetAspect) {
            cropHeight = sourceAspect / targetAspect;
        }
        cropWidth /= zoom;
        cropHeight /= zoom;
        double halfWidth = cropWidth / 2.0;
        double halfHeight = cropHeight / 2.0;
        double safeCenterX = clamp(centerX, halfWidth, 1.0 - halfWidth);
        double safeCenterY = clamp(centerY, halfHeight, 1.0 - halfHeight);
        return new Crop(
                safeCenterX - halfWidth,
                safeCenterY - halfHeight,
                safeCenterX + halfWidth,
                safeCenterY + halfHeight
        );
    }

    /** A JFIF APP0 segment with density units set to dots-per-inch. */
    public static byte[] jfifApp0Segment(int dpi) {
        if (dpi < 1 || dpi > 65_535) {
            throw new IllegalArgumentException("JFIF density must be between 1 and 65535 DPI");
        }
        return new byte[] {
                (byte) 0xff, (byte) 0xe0, 0x00, 0x10,
                0x4a, 0x46, 0x49, 0x46, 0x00,
                0x01, 0x02, 0x01,
                (byte) ((dpi >>> 8) & 0xff), (byte) (dpi & 0xff),
                (byte) ((dpi >>> 8) & 0xff), (byte) (dpi & 0xff),
                0x00, 0x00
        };
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
