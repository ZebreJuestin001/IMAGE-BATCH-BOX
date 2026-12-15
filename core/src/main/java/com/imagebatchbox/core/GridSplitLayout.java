package com.imagebatchbox.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Exact row-major grid geometry. Integer boundaries preserve every source pixel. */
public final class GridSplitLayout {
    public static final int MIN_AXIS = 2;
    public static final int MAX_AXIS = 10;
    public static final int MAX_TILES = 64;

    public static final class Tile {
        public final int row;
        public final int column;
        public final int left;
        public final int top;
        public final int width;
        public final int height;

        private Tile(int row, int column, int left, int top, int width, int height) {
            this.row = row;
            this.column = column;
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
        }

        public int right() { return left + width; }
        public int bottom() { return top + height; }
        public long pixelCount() { return (long) width * height; }
    }

    public static final class Plan {
        public final int sourceWidth;
        public final int sourceHeight;
        public final int rows;
        public final int columns;
        public final List<Tile> tiles;

        private Plan(int sourceWidth, int sourceHeight, int rows, int columns, List<Tile> tiles) {
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
            this.rows = rows;
            this.columns = columns;
            this.tiles = Collections.unmodifiableList(tiles);
        }

        public int tileCount() { return tiles.size(); }
        public long totalPixels() {
            long total = 0L;
            for (Tile tile : tiles) total += tile.pixelCount();
            return total;
        }
    }

    private GridSplitLayout() {}

    public static Plan create(int width, int height, int rows, int columns) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Source image dimensions must be positive");
        }
        if (rows < MIN_AXIS || rows > MAX_AXIS || columns < MIN_AXIS || columns > MAX_AXIS) {
            throw new IllegalArgumentException("Rows and columns must each be between 2 and 10");
        }
        if ((long) rows * columns > MAX_TILES) {
            throw new IllegalArgumentException("A split can contain at most 64 tiles");
        }
        if (height < rows || width < columns) {
            throw new IllegalArgumentException("Image is too small for the selected grid");
        }

        List<Tile> tiles = new ArrayList<>(rows * columns);
        for (int row = 0; row < rows; row++) {
            int top = (int) ((long) row * height / rows);
            int bottom = (int) ((long) (row + 1) * height / rows);
            for (int column = 0; column < columns; column++) {
                int left = (int) ((long) column * width / columns);
                int right = (int) ((long) (column + 1) * width / columns);
                tiles.add(new Tile(row, column, left, top, right - left, bottom - top));
            }
        }
        return new Plan(width, height, rows, columns, tiles);
    }
}
