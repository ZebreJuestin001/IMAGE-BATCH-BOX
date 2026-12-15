package com.imagebatchbox.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deterministic, memory-bounded geometry for vertical or horizontal image stitching. */
public final class StitchLayout {
    public enum Direction { VERTICAL, HORIZONTAL }
    public static final class Size {
        public final int width, height;
        public Size(int width, int height) {
            if (width <= 0 || height <= 0) throw new IllegalArgumentException("Image dimensions must be positive");
            this.width = width; this.height = height;
        }
    }
    public static final class Rect {
        public final int left, top, width, height;
        private Rect(int left, int top, int width, int height) {
            this.left = left; this.top = top; this.width = width; this.height = height;
        }
    }
    public static final class Plan {
        public final int width, height, gap;
        public final double scale;
        public final List<Rect> destinations;
        private Plan(int width, int height, int gap, double scale, List<Rect> destinations) {
            this.width = width; this.height = height; this.gap = gap; this.scale = scale;
            this.destinations = Collections.unmodifiableList(destinations);
        }
        public long pixelCount() { return (long) width * height; }
    }
    private StitchLayout() {}

    public static Plan create(List<Size> sources, Direction direction, int requestedGap,
                              int maxCrossAxis, int maxLongSide, long maxPixels) {
        if (sources == null || sources.size() < 2 || sources.size() > 30)
            throw new IllegalArgumentException("Select between 2 and 30 images");
        if (direction == null) throw new IllegalArgumentException("Stitch direction is required");
        if (maxCrossAxis < 1 || maxLongSide < 1 || maxPixels < 1)
            throw new IllegalArgumentException("Output limits must be positive");
        int baseCross = 1;
        double[] ratios = new double[sources.size()];
        for (int i = 0; i < sources.size(); i++) {
            Size source = sources.get(i);
            if (source == null) throw new IllegalArgumentException("Source image size is missing");
            int cross = direction == Direction.VERTICAL ? source.width : source.height;
            int along = direction == Direction.VERTICAL ? source.height : source.width;
            baseCross = Math.max(baseCross, cross);
            ratios[i] = along / (double) cross;
        }
        baseCross = Math.max(1, Math.min(baseCross, maxCrossAxis));
        int cross = baseCross;
        int safeGap = Math.max(0, Math.min(500, requestedGap));
        for (int attempt = 0; attempt < 96; attempt++) {
            double factor = cross / (double) baseCross;
            int gap = (int) Math.round(safeGap * factor);
            long alongTotal = (long) gap * (sources.size() - 1);
            for (double ratio : ratios) alongTotal += Math.max(1L, Math.round(ratio * cross));
            long pixels = (long) cross * alongTotal;
            if (alongTotal <= maxLongSide && pixels <= maxPixels && alongTotal <= Integer.MAX_VALUE) {
                List<Rect> rects = new ArrayList<>(sources.size());
                int cursor = 0;
                for (double ratio : ratios) {
                    int along = (int) Math.max(1L, Math.round(ratio * cross));
                    if (direction == Direction.VERTICAL) rects.add(new Rect(0, cursor, cross, along));
                    else rects.add(new Rect(cursor, 0, along, cross));
                    cursor += along + gap;
                }
                int finalAlong = (int) alongTotal;
                return new Plan(direction == Direction.VERTICAL ? cross : finalAlong,
                    direction == Direction.VERTICAL ? finalAlong : cross, gap, factor, rects);
            }
            double reduction = 1.0;
            if (alongTotal > maxLongSide) reduction = Math.min(reduction, maxLongSide / (double) alongTotal);
            if (pixels > maxPixels) reduction = Math.min(reduction, Math.sqrt(maxPixels / (double) pixels));
            int next = (int) Math.floor(cross * reduction * 0.995);
            if (next >= cross) next = cross - 1;
            if (next < 1) break;
            cross = next;
        }
        throw new IllegalArgumentException("Selected images are too long for the safe output memory limit");
    }
}
