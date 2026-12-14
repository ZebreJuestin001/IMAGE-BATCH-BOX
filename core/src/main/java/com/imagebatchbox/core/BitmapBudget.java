package com.imagebatchbox.core;

/** Conservative working-bitmap dimension limit derived from the Android app heap size. */
public final class BitmapBudget {
    private static final long MB = 1024L * 1024L;
    private BitmapBudget() {}

    public static int effectiveMaxDimension(long maxHeapBytes, int requestedDimension) {
        long heap = Math.max(maxHeapBytes, 64L * MB);
        long budget = Math.max(8L * MB, Math.min(24L * MB, heap / 12L));
        long pixels = budget / 4L;
        int memoryDimension = (int) Math.sqrt(pixels);
        memoryDimension = Math.max(1024, Math.min(2304, memoryDimension));
        int requested = Math.max(320, Math.min(4096, requestedDimension));
        return Math.min(requested, memoryDimension);
    }
}
