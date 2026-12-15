package com.imagebatchbox.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Deterministic, memory-free physical page packing for ID-photo print sheets.
 * Coordinates and dimensions are millimetres from the page's top-left corner.
 */
public final class PrintLayoutSpec {
    public static final int MAX_PHOTOS = 20;
    public static final int MAX_COPIES_PER_PHOTO = 20;
    public static final int MAX_PLACEMENTS = 300;
    private static final double EPSILON = 0.000001;

    public static final class PaperPreset {
        public final String id;
        public final String label;
        public final double widthMm;
        public final double heightMm;

        private PaperPreset(String id, String label, double widthMm, double heightMm) {
            this.id = id;
            this.label = label;
            this.widthMm = widthMm;
            this.heightMm = heightMm;
        }
    }

    public static final class Photo {
        public final String id;
        public final double widthMm;
        public final double heightMm;
        public final int copies;

        public Photo(String id, double widthMm, double heightMm, int copies) {
            this.id = id;
            this.widthMm = widthMm;
            this.heightMm = heightMm;
            this.copies = copies;
        }
    }

    public static final class Placement {
        public final int photoIndex;
        public final int copyNumber;
        public final double xMm;
        public final double yMm;
        public final double widthMm;
        public final double heightMm;

        private Placement(int photoIndex, int copyNumber, double xMm, double yMm,
                          double widthMm, double heightMm) {
            this.photoIndex = photoIndex;
            this.copyNumber = copyNumber;
            this.xMm = xMm;
            this.yMm = yMm;
            this.widthMm = widthMm;
            this.heightMm = heightMm;
        }

        public double rightMm() { return xMm + widthMm; }
        public double bottomMm() { return yMm + heightMm; }
    }

    public static final class Page {
        public final int number;
        public final List<Placement> placements;

        private Page(int number, List<Placement> placements) {
            this.number = number;
            this.placements = Collections.unmodifiableList(new ArrayList<>(placements));
        }
    }

    public static final class Layout {
        public final PaperPreset paper;
        public final double marginMm;
        public final double gapMm;
        public final int totalCopies;
        public final List<Page> pages;

        private Layout(PaperPreset paper, double marginMm, double gapMm,
                       int totalCopies, List<Page> pages) {
            this.paper = paper;
            this.marginMm = marginMm;
            this.gapMm = gapMm;
            this.totalCopies = totalCopies;
            this.pages = Collections.unmodifiableList(new ArrayList<>(pages));
        }
    }

    private static final List<PaperPreset> PAPERS = Collections.unmodifiableList(java.util.Arrays.asList(
            new PaperPreset("a4", "A4", 210.0, 297.0),
            new PaperPreset("a5", "A5", 148.0, 210.0),
            new PaperPreset("letter", "US Letter", 215.9, 279.4),
            new PaperPreset("photo_4x6", "4×6 英寸相纸", 101.6, 152.4),
            new PaperPreset("photo_5x7", "5×7 英寸相纸", 127.0, 177.8)
    ));

    private PrintLayoutSpec() {}

    public static List<PaperPreset> papers() { return PAPERS; }

    /**
     * Creates a validated user-defined paper size. The same physical limits as
     * the layout engine apply: each edge must be between 50 and 500 mm.
     */
    public static PaperPreset customPaper(String label, double widthMm, double heightMm) {
        if (!Double.isFinite(widthMm) || !Double.isFinite(heightMm)
                || widthMm < 50.0 || heightMm < 50.0
                || widthMm > 500.0 || heightMm > 500.0) {
            throw new IllegalArgumentException("Custom paper edges must be between 50 and 500 mm");
        }
        String safeLabel = label == null ? "" : label.trim();
        if (safeLabel.isEmpty()) safeLabel = "自定义纸张";
        if (safeLabel.length() > 24) safeLabel = safeLabel.substring(0, 24);
        return new PaperPreset("custom", safeLabel, widthMm, heightMm);
    }

    public static PaperPreset findPaper(String id) {
        if (id == null) return null;
        for (PaperPreset paper : PAPERS) {
            if (paper.id.equals(id)) return paper;
        }
        return null;
    }

    public static Layout layout(List<Photo> photos, String paperId,
                               double marginMm, double gapMm) {
        PaperPreset paper = findPaper(paperId);
        if (paper == null) throw new IllegalArgumentException("Unknown paper preset");
        return layout(photos, paper, marginMm, gapMm);
    }

    public static Layout layout(List<Photo> photos, PaperPreset paper,
                                double marginMm, double gapMm) {
        if (photos == null || photos.isEmpty() || photos.size() > MAX_PHOTOS) {
            throw new IllegalArgumentException("Select between 1 and " + MAX_PHOTOS + " photos");
        }
        if (paper == null || !Double.isFinite(paper.widthMm) || !Double.isFinite(paper.heightMm)
                || paper.widthMm < 50.0 || paper.heightMm < 50.0
                || paper.widthMm > 500.0 || paper.heightMm > 500.0) {
            throw new IllegalArgumentException("Invalid paper geometry");
        }
        if (!Double.isFinite(marginMm) || marginMm < 0.0 || marginMm > 30.0
                || !Double.isFinite(gapMm) || gapMm < 0.0 || gapMm > 20.0) {
            throw new IllegalArgumentException("Margin or gap is outside the supported range");
        }

        double left = marginMm;
        double top = marginMm;
        double right = paper.widthMm - marginMm;
        double bottom = paper.heightMm - marginMm;
        double usableWidth = right - left;
        double usableHeight = bottom - top;
        if (usableWidth <= 0.0 || usableHeight <= 0.0) {
            throw new IllegalArgumentException("Margins leave no printable page area");
        }

        int totalCopies = 0;
        for (Photo photo : photos) {
            if (photo == null || photo.id == null || photo.id.trim().isEmpty()
                    || !Double.isFinite(photo.widthMm) || !Double.isFinite(photo.heightMm)
                    || photo.widthMm < 5.0 || photo.heightMm < 5.0
                    || photo.widthMm > 500.0 || photo.heightMm > 500.0) {
                throw new IllegalArgumentException("Invalid photo dimensions");
            }
            if (photo.copies < 1 || photo.copies > MAX_COPIES_PER_PHOTO) {
                throw new IllegalArgumentException("Each photo must have 1–20 copies");
            }
            if (photo.widthMm > usableWidth + EPSILON || photo.heightMm > usableHeight + EPSILON) {
                throw new IllegalArgumentException("A photo is larger than the printable area; reduce print size");
            }
            totalCopies += photo.copies;
            if (totalCopies > MAX_PLACEMENTS) {
                throw new IllegalArgumentException("The sheet would contain too many photo placements");
            }
        }

        List<Page> pages = new ArrayList<>();
        List<Placement> current = new ArrayList<>();
        double x = left;
        double y = top;
        double rowHeight = 0.0;

        for (int photoIndex = 0; photoIndex < photos.size(); photoIndex++) {
            Photo photo = photos.get(photoIndex);
            for (int copy = 1; copy <= photo.copies; copy++) {
                if (x > left + EPSILON && x + photo.widthMm > right + EPSILON) {
                    x = left;
                    y += rowHeight + gapMm;
                    rowHeight = 0.0;
                }

                if (y + photo.heightMm > bottom + EPSILON) {
                    if (!current.isEmpty()) {
                        pages.add(new Page(pages.size() + 1, current));
                        current = new ArrayList<>();
                    }
                    x = left;
                    y = top;
                    rowHeight = 0.0;
                }

                if (x + photo.widthMm > right + EPSILON
                        || y + photo.heightMm > bottom + EPSILON) {
                    throw new IllegalArgumentException("A photo cannot fit on the selected paper");
                }

                current.add(new Placement(photoIndex, copy, x, y,
                        photo.widthMm, photo.heightMm));
                x += photo.widthMm + gapMm;
                rowHeight = Math.max(rowHeight, photo.heightMm);
            }
        }

        if (!current.isEmpty()) pages.add(new Page(pages.size() + 1, current));
        return new Layout(paper, marginMm, gapMm, totalCopies, pages);
    }
}
