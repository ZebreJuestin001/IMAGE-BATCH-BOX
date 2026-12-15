package com.imagebatchbox.core;

import java.util.Locale;

/** Small, deterministic ARGB tone and filter operations shared by Android and JVM tests. */
public final class PixelMath {
    private PixelMath() {}

    public static int clampAdjustment(int value) {
        return Math.max(-100, Math.min(100, value));
    }

    public static int clampStrength(int value) {
        return Math.max(0, Math.min(100, value));
    }

    public static int adjustArgb(
            int color,
            int brightness,
            int contrast,
            int saturation,
            int temperature,
            String filter
    ) {
        int alpha = (color >>> 24) & 0xff;
        double r = (color >>> 16) & 0xff;
        double g = (color >>> 8) & 0xff;
        double b = color & 0xff;

        double contrastFactor = 1.0 + clampAdjustment(contrast) / 100.0;
        double brightnessOffset = clampAdjustment(brightness) * 2.55;
        double temperatureOffset = clampAdjustment(temperature) * 0.42;

        r = (r - 127.5) * contrastFactor + 127.5 + brightnessOffset + temperatureOffset;
        g = (g - 127.5) * contrastFactor + 127.5 + brightnessOffset;
        b = (b - 127.5) * contrastFactor + 127.5 + brightnessOffset - temperatureOffset;

        double luminance = 0.213 * r + 0.715 * g + 0.072 * b;
        double saturationFactor = 1.0 + clampAdjustment(saturation) / 100.0;
        r = luminance + (r - luminance) * saturationFactor;
        g = luminance + (g - luminance) * saturationFactor;
        b = luminance + (b - luminance) * saturationFactor;

        String mode = filter == null ? "NONE" : filter.toUpperCase(Locale.ROOT);
        switch (mode) {
            case "GRAYSCALE":
                r = g = b = 0.213 * r + 0.715 * g + 0.072 * b;
                break;
            case "SEPIA": {
                double nr = 0.393 * r + 0.769 * g + 0.189 * b;
                double ng = 0.349 * r + 0.686 * g + 0.168 * b;
                double nb = 0.272 * r + 0.534 * g + 0.131 * b;
                r = nr; g = ng; b = nb;
                break;
            }
            case "VINTAGE": {
                double nr = 0.393 * r + 0.769 * g + 0.189 * b;
                double ng = 0.349 * r + 0.686 * g + 0.168 * b;
                double nb = 0.272 * r + 0.534 * g + 0.131 * b;
                r = r * 0.62 + nr * 0.38 + 5.0;
                g = g * 0.62 + ng * 0.38 + 2.0;
                b = b * 0.62 + nb * 0.38 - 4.0;
                break;
            }
            case "COOL":
                r -= 5.0; b += 10.0;
                break;
            case "WARM":
                r += 10.0; b -= 6.0;
                break;
            default:
                break;
        }

        return (alpha << 24) | (toByte(r) << 16) | (toByte(g) << 8) | toByte(b);
    }

    private static int toByte(double value) {
        return (int) Math.round(Math.max(0.0, Math.min(255.0, value)));
    }
}
