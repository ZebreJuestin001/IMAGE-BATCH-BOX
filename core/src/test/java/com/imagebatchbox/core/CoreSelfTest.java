package com.imagebatchbox.core;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Dependency-free smoke tests; run with scripts/run_core_tests.sh. */
public final class CoreSelfTest {
    private static int passed = 0;
    public static void main(String[] args) throws Exception {
        testTemplateExpansion();
        testFilenameSanitization();
        testSha256KnownVector();
        testTaskTransitions();
        testHashStreamingAndDistinctInputs();
        testInterruptedTaskRecoveryPolicy();
        testResumeSkipsSucceededItems();
        testBitmapBudgetBounds();
        testRotationNormalization();
        testCropNormalization();
        testCropMinimumArea();
        testCropRejectsNonFiniteValues();
        testNeutralPixelIdentity();
        testGrayscaleFilter();
        testSepiaFilter();
        testTemperatureDirection();
        testSaturationZero();
        testBrightnessClamping();
        testAdjustmentClamping();
        testAlphaPreservation();
        testVerticalStitchLayout();
        testHorizontalStitchLayout();
        testStitchSpacing();
        testStitchPixelBudget();
        testStitchLongSideLimit();
        testStitchRejectsInvalidCount();
        testStitchRejectsImpossibleAspectRatio();
        testGridSplitTwoByTwo();
        testGridSplitRemainderCoverage();
        testGridSplitFourByFour();
        testGridSplitCustomGrid();
        testGridSplitMaximumTileCount();
        testGridSplitRejectsInvalidRows();
        testGridSplitRejectsRowsAboveLimit();
        testGridSplitRejectsTooManyTiles();
        testGridSplitRejectsSmallSource();
        testGridSplitRejectsNonPositiveDimensions();
        testIdPhotoPresetCatalog();
        testIdPhotoPixelsAt300Dpi();
        testIdPhotoPixelsAt600Dpi();
        testIdPhotoSquarePixels();
        testIdPhotoCropWideSource();
        testIdPhotoCropTallSource();
        testIdPhotoCropExactRatio();
        testIdPhotoCropCenterClamp();
        testIdPhotoCropZoom();
        testIdPhotoRejectsInvalidPhysicalSize();
        testIdPhotoRejectsInvalidDpi();
        testIdPhotoRejectsPixelBudget();
        testIdPhotoJfifDensitySegment();
        testPrintPaperCatalog();
        testPrintCustomPaperFactory();
        testPrintCustomPaperLayout();
        testPrintCustomPaperRejectsBounds();
        testPrintMixedCopyCounts();
        testPrintLandscapeCustomPaper();
        testPrintCustomPaperLabelFallback();
        testPrintA5Preset();
        testPrintLetterPreset();
        testPrintFiveBySevenPreset();
        testPrintCustomPaperRejectsNonFinite();
        testPrintManualLayoutMovesPlacements();
        testPrintManualLayoutRotatesPlacements();
        testPrintManualLayoutRejectsBounds();
        testPrintManualLayoutRejectsOverlap();
        testPrintManualLayoutRejectsMissingCopies();
        testPrintManualLayoutRejectsDuplicates();
        testPrintManualLayoutRejectsInvalidRotation();
        testPrintManualLayoutRejectsExcessiveScale();
        testPrintManualLayoutAcceptsMaximumScale();
        testPrintCopiesPackOn4x6();
        testPrintMixedPhotoSizes();
        testPrintA4Packing();
        testPrintPagination();
        testPrintMarginsAndGap();
        testPrintRejectsOversizedPhoto();
        testPrintRejectsInvalidPhotoDimensions();
        testPrintRejectsInvalidCopyCount();
        testPrintRejectsTooManyPhotos();
        testPrintRejectsTooManyPlacements();
        testPrintRejectsInvalidPaperGeometry();
        testPrintLayoutDeterministic();
        System.out.println("CORE_TESTS: " + passed + "/82 passed");
    }
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        passed++;
        System.out.println("PASS: " + name);
    }
    private static void testTemplateExpansion() {
        String value = NameTemplate.render("{name}_{date}_{index}_{width}x{height}",
                NameTemplate.variables("holiday", 2, "20261213", 1920, 1080, "jpg", "1234567890"));
        check("holiday_20261213_0002_1920x1080".equals(value), "template expansion");
    }
    private static void testFilenameSanitization() {
        String value = NameTemplate.render("../bad:name?", Map.of());
        check(!value.contains("/") && !value.contains("..") && value.contains("_"), "filename sanitization");
    }
    private static void testSha256KnownVector() throws Exception {
        String value = Hashing.sha256(new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)));
        check("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad".equals(value), "SHA-256 known vector");
    }
    private static void testTaskTransitions() {
        check(TaskStateMachine.canTransition(TaskStateMachine.State.PENDING, TaskStateMachine.State.PROCESSING)
                && !TaskStateMachine.canTransition(TaskStateMachine.State.SUCCEEDED, TaskStateMachine.State.PROCESSING),
                "task state transition guard");
    }
    private static void testHashStreamingAndDistinctInputs() throws Exception {
        String a = Hashing.sha256(new ByteArrayInputStream("same".getBytes(StandardCharsets.UTF_8)));
        String b = Hashing.sha256(new ByteArrayInputStream("different".getBytes(StandardCharsets.UTF_8)));
        check(!a.equals(b), "distinct content hashes differ");
    }
    private static void testInterruptedTaskRecoveryPolicy() {
        check("FAILED".equals(BatchResumePolicy.normalizeAfterRestart("PROCESSING"))
                && "SUCCEEDED".equals(BatchResumePolicy.normalizeAfterRestart("SUCCEEDED")),
                "interrupted task recovery policy");
    }
    private static void testResumeSkipsSucceededItems() {
        check(!BatchResumePolicy.shouldRetry("SUCCEEDED")
                && BatchResumePolicy.shouldRetry("FAILED")
                && BatchResumePolicy.shouldRetry("QUEUED"),
                "resume skips succeeded items");
    }
    private static void testBitmapBudgetBounds() {
        int low = BitmapBudget.effectiveMaxDimension(128L * 1024L * 1024L, 4096);
        int high = BitmapBudget.effectiveMaxDimension(1024L * 1024L * 1024L, 4096);
        check(low >= 1024 && low <= 2304 && high == 2304
                && BitmapBudget.effectiveMaxDimension(512L * 1024L * 1024L, 1600) <= 1600,
                "bitmap memory budget bounds");
    }
    private static void testRotationNormalization() {
        check(TransformPolicy.normalizeRotation(450) == 90
                && TransformPolicy.normalizeRotation(-90) == 270
                && TransformPolicy.normalizeRotation(360) == 0,
                "quarter-turn rotation normalization");
    }
    private static void testCropNormalization() {
        float[] rect = TransformPolicy.normalizeCrop(-0.2f, 0.7f, 0.8f, 0.1f);
        check(rect[0] == 0f && rect[1] == 0.1f && rect[2] == 0.8f && rect[3] == 0.7f,
                "crop bounds clamp and order");
    }
    private static void testCropMinimumArea() {
        check(TransformPolicy.isUsableCrop(0.1f, 0.1f, 0.9f, 0.9f)
                && !TransformPolicy.isUsableCrop(0.2f, 0.2f, 0.24f, 0.9f),
                "crop minimum edge guard");
    }
    private static void testCropRejectsNonFiniteValues() {
        check(!TransformPolicy.isUsableCrop(Float.NaN, 0f, 1f, 1f)
                && !TransformPolicy.isUsableCrop(0f, 0f, Float.POSITIVE_INFINITY, 1f),
                "crop rejects non-finite coordinates");
    }
    private static void testNeutralPixelIdentity() {
        int color = 0xff336699;
        check(PixelMath.adjustArgb(color, 0, 0, 0, 0, "NONE") == color,
                "neutral pixel adjustment is identity");
    }
    private static void testGrayscaleFilter() {
        int color = PixelMath.adjustArgb(0xff336699, 0, 0, 0, 0, "GRAYSCALE");
        int r = (color >>> 16) & 0xff;
        int g = (color >>> 8) & 0xff;
        int b = color & 0xff;
        check(r == g && g == b, "grayscale filter removes chroma");
    }
    private static void testSepiaFilter() {
        int color = PixelMath.adjustArgb(0xff336699, 0, 0, 0, 0, "SEPIA");
        int r = (color >>> 16) & 0xff;
        int g = (color >>> 8) & 0xff;
        int b = color & 0xff;
        check(r > g && g > b, "sepia filter creates warm channel ordering");
    }
    private static void testTemperatureDirection() {
        int warm = PixelMath.adjustArgb(0xff808080, 0, 0, 0, 100, "NONE");
        int cool = PixelMath.adjustArgb(0xff808080, 0, 0, 0, -100, "NONE");
        check(((warm >>> 16) & 0xff) > (warm & 0xff)
                && ((cool >>> 16) & 0xff) < (cool & 0xff),
                "temperature moves red and blue channels in opposite directions");
    }
    private static void testSaturationZero() {
        int color = PixelMath.adjustArgb(0xffc04020, 0, 0, -100, 0, "NONE");
        int r = (color >>> 16) & 0xff;
        int g = (color >>> 8) & 0xff;
        int b = color & 0xff;
        check(r == g && g == b, "zero saturation produces neutral luminance");
    }
    private static void testBrightnessClamping() {
        int bright = PixelMath.adjustArgb(0xff101010, 100, 0, 0, 0, "NONE");
        int dark = PixelMath.adjustArgb(0xfff0f0f0, -100, 0, 0, 0, "NONE");
        check((bright & 0xff) == 255 && (dark & 0xff) == 0,
                "brightness clamps channels without integer wraparound");
    }
    private static void testAdjustmentClamping() {
        check(PixelMath.clampAdjustment(999) == 100
                && PixelMath.clampAdjustment(-999) == -100
                && PixelMath.clampStrength(999) == 100
                && PixelMath.clampStrength(-1) == 0,
                "enhancement parameters are bounded");
    }
    private static void testAlphaPreservation() {
        int result = PixelMath.adjustArgb(0x7f336699, 10, 20, 30, 40, "WARM");
        check(((result >>> 24) & 0xff) == 0x7f, "pixel adjustment preserves alpha");
    }

    private static void testVerticalStitchLayout() {
        StitchLayout.Plan plan = StitchLayout.create(
                java.util.List.of(new StitchLayout.Size(100, 200), new StitchLayout.Size(200, 100)),
                StitchLayout.Direction.VERTICAL, 0, 200, 2000, 1_000_000L);
        check(plan.width == 200 && plan.height == 500
                && plan.destinations.get(0).height == 400
                && plan.destinations.get(1).height == 100,
                "vertical stitch aligns widths and preserves aspect ratios");
    }
    private static void testHorizontalStitchLayout() {
        StitchLayout.Plan plan = StitchLayout.create(
                java.util.List.of(new StitchLayout.Size(200, 100), new StitchLayout.Size(100, 200)),
                StitchLayout.Direction.HORIZONTAL, 0, 200, 2000, 1_000_000L);
        check(plan.height == 200 && plan.width == 500
                && plan.destinations.get(0).width == 400
                && plan.destinations.get(1).width == 100,
                "horizontal stitch aligns heights and preserves aspect ratios");
    }
    private static void testStitchSpacing() {
        StitchLayout.Plan plan = StitchLayout.create(
                java.util.List.of(new StitchLayout.Size(100, 100), new StitchLayout.Size(100, 100)),
                StitchLayout.Direction.VERTICAL, 12, 100, 1000, 100_000L);
        check(plan.width == 100 && plan.height == 212 && plan.gap == 12
                && plan.destinations.get(1).top == 112,
                "stitch spacing is included in output geometry");
    }
    private static void testStitchPixelBudget() {
        StitchLayout.Plan plan = StitchLayout.create(
                java.util.List.of(new StitchLayout.Size(4000, 8000), new StitchLayout.Size(4000, 8000)),
                StitchLayout.Direction.VERTICAL, 20, 4000, 20_000, 4_000_000L);
        check(plan.pixelCount() <= 4_000_000L && plan.width <= 4000,
                "stitch output obeys pixel memory budget");
    }
    private static void testStitchLongSideLimit() {
        StitchLayout.Plan plan = StitchLayout.create(
                java.util.List.of(new StitchLayout.Size(1000, 9000), new StitchLayout.Size(1000, 9000)),
                StitchLayout.Direction.VERTICAL, 0, 1000, 5000, 10_000_000L);
        check(plan.height <= 5000, "stitch output obeys maximum long-side limit");
    }
    private static void testStitchRejectsInvalidCount() {
        boolean rejected = false;
        try {
            StitchLayout.create(java.util.List.of(new StitchLayout.Size(10, 10)),
                    StitchLayout.Direction.VERTICAL, 0, 100, 100, 10_000L);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "stitch requires at least two images");
    }
    private static void testStitchRejectsImpossibleAspectRatio() {
        boolean rejected = false;
        try {
            StitchLayout.create(java.util.List.of(new StitchLayout.Size(1, 100_000), new StitchLayout.Size(1, 100_000)),
                    StitchLayout.Direction.VERTICAL, 0, 100, 1000, 1000L);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "stitch rejects impossible output dimensions");
    }


    private static void testGridSplitTwoByTwo() {
        GridSplitLayout.Plan plan = GridSplitLayout.create(100, 80, 2, 2);
        GridSplitLayout.Tile first = plan.tiles.get(0);
        GridSplitLayout.Tile last = plan.tiles.get(3);
        check(plan.tileCount() == 4 && first.width == 50 && first.height == 40
                && last.left == 50 && last.top == 40,
                "2x2 grid creates four equal tiles");
    }
    private static void testGridSplitRemainderCoverage() {
        GridSplitLayout.Plan plan = GridSplitLayout.create(10, 8, 3, 3);
        GridSplitLayout.Tile first = plan.tiles.get(0);
        GridSplitLayout.Tile last = plan.tiles.get(8);
        check(plan.tileCount() == 9 && plan.totalPixels() == 80
                && first.left == 0 && first.top == 0
                && last.right() == 10 && last.bottom() == 8
                && plan.tiles.get(2).width == 4 && plan.tiles.get(6).height == 3,
                "3x3 grid distributes remainder pixels without gaps");
    }
    private static void testGridSplitFourByFour() {
        GridSplitLayout.Plan plan = GridSplitLayout.create(4096, 2048, 4, 4);
        check(plan.tileCount() == 16 && plan.tiles.get(0).width == 1024
                && plan.tiles.get(0).height == 512,
                "4x4 grid creates sixteen equal tiles");
    }
    private static void testGridSplitCustomGrid() {
        GridSplitLayout.Plan plan = GridSplitLayout.create(31, 53, 5, 3);
        check(plan.tileCount() == 15 && plan.totalPixels() == 31L * 53L
                && plan.rows == 5 && plan.columns == 3,
                "custom 5x3 grid covers the full image");
    }
    private static void testGridSplitMaximumTileCount() {
        GridSplitLayout.Plan plan = GridSplitLayout.create(100, 100, 8, 8);
        check(plan.tileCount() == 64 && plan.totalPixels() == 10_000L,
                "grid accepts the 64-tile safety boundary");
    }
    private static void testGridSplitRejectsInvalidRows() {
        boolean rejected = false;
        try { GridSplitLayout.create(100, 100, 1, 3); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "grid rejects fewer than two rows");
    }
    private static void testGridSplitRejectsRowsAboveLimit() {
        boolean rejected = false;
        try { GridSplitLayout.create(100, 100, 11, 2); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "grid rejects more than ten rows");
    }
    private static void testGridSplitRejectsTooManyTiles() {
        boolean rejected = false;
        try { GridSplitLayout.create(100, 100, 9, 8); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "grid rejects more than 64 tiles");
    }
    private static void testGridSplitRejectsSmallSource() {
        boolean rejected = false;
        try { GridSplitLayout.create(1, 100, 2, 2); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "grid rejects images smaller than selected grid");
    }
    private static void testGridSplitRejectsNonPositiveDimensions() {
        boolean rejected = false;
        try { GridSplitLayout.create(0, 100, 2, 2); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "grid rejects non-positive image dimensions");
    }


    private static void testIdPhotoPresetCatalog() {
        check(IdPhotoSpec.presets().size() == 5
                && IdPhotoSpec.findPreset("jp_passport") != null
                && IdPhotoSpec.findPreset("missing") == null,
                "ID photo preset catalog and lookup");
    }
    private static void testIdPhotoPixelsAt300Dpi() {
        IdPhotoSpec.PixelSize size = IdPhotoSpec.toPixels(25, 35, 300);
        check(size.width == 295 && size.height == 413 && size.dpi == 300,
                "25x35 mm maps to 295x413 pixels at 300 DPI");
    }
    private static void testIdPhotoPixelsAt600Dpi() {
        IdPhotoSpec.PixelSize size = IdPhotoSpec.toPixels(25, 35, 600);
        check(size.width == 591 && size.height == 827,
                "25x35 mm maps to 591x827 pixels at 600 DPI");
    }
    private static void testIdPhotoSquarePixels() {
        IdPhotoSpec.PixelSize size = IdPhotoSpec.toPixels(51, 51, 300);
        check(size.width == 602 && size.height == 602,
                "51x51 mm square preset keeps equal pixel dimensions");
    }
    private static void testIdPhotoCropWideSource() {
        IdPhotoSpec.Crop crop = IdPhotoSpec.centerCrop(4000, 2000, 1.0);
        check(Math.abs(crop.width() - 0.5) < 0.000001
                && Math.abs(crop.height() - 1.0) < 0.000001
                && Math.abs(crop.left - 0.25) < 0.000001,
                "wide source crops horizontally to target aspect");
    }
    private static void testIdPhotoCropTallSource() {
        IdPhotoSpec.Crop crop = IdPhotoSpec.centerCrop(2000, 4000, 1.0);
        check(Math.abs(crop.width() - 1.0) < 0.000001
                && Math.abs(crop.height() - 0.5) < 0.000001
                && Math.abs(crop.top - 0.25) < 0.000001,
                "tall source crops vertically to target aspect");
    }
    private static void testIdPhotoCropExactRatio() {
        IdPhotoSpec.Crop crop = IdPhotoSpec.centerCrop(700, 900, 7.0 / 9.0);
        check(crop.left == 0.0 && crop.top == 0.0
                && crop.right == 1.0 && crop.bottom == 1.0,
                "matching source and target aspect keeps full frame");
    }
    private static void testIdPhotoCropCenterClamp() {
        IdPhotoSpec.Crop crop = IdPhotoSpec.crop(4000, 2000, 1.0, 0.0, 1.0, 1.0);
        check(Math.abs(crop.left) < 0.000001 && Math.abs(crop.right - 0.5) < 0.000001
                && crop.top == 0.0 && crop.bottom == 1.0,
                "crop center clamps to keep the crop inside source bounds");
    }
    private static void testIdPhotoCropZoom() {
        IdPhotoSpec.Crop crop = IdPhotoSpec.crop(4000, 2000, 1.0, 0.5, 0.5, 2.0);
        check(Math.abs(crop.width() - 0.25) < 0.000001
                && Math.abs(crop.height() - 0.5) < 0.000001,
                "crop zoom narrows the frame while preserving target aspect");
    }
    private static void testIdPhotoRejectsInvalidPhysicalSize() {
        boolean rejected = false;
        try { IdPhotoSpec.toPixels(9, 35, 300); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "ID photo rejects physical sizes below 10 mm");
    }
    private static void testIdPhotoRejectsInvalidDpi() {
        boolean rejected = false;
        try { IdPhotoSpec.toPixels(25, 35, 0); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "ID photo rejects invalid DPI");
    }
    private static void testIdPhotoRejectsPixelBudget() {
        boolean rejected = false;
        try { IdPhotoSpec.toPixels(70, 70, 1200); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "ID photo output obeys the five-megapixel safety budget");
    }
    private static void testIdPhotoJfifDensitySegment() {
        byte[] segment = IdPhotoSpec.jfifApp0Segment(300);
        check(segment.length == 18 && (segment[0] & 0xff) == 0xff
                && (segment[1] & 0xff) == 0xe0 && segment[3] == 0x10
                && segment[11] == 1 && segment[12] == 1 && segment[13] == 44
                && segment[14] == 1 && segment[15] == 44,
                "JFIF APP0 segment stores 300 DPI in both axes");
    }

    private static void testPrintPaperCatalog() {
        PrintLayoutSpec.PaperPreset a4 = PrintLayoutSpec.findPaper("a4");
        PrintLayoutSpec.PaperPreset photo = PrintLayoutSpec.findPaper("photo_4x6");
        check(PrintLayoutSpec.papers().size() == 5 && a4 != null && photo != null
                && a4.widthMm == 210.0 && a4.heightMm == 297.0
                && Math.abs(photo.widthMm - 101.6) < 0.000001
                && Math.abs(photo.heightMm - 152.4) < 0.000001,
                "print paper catalog has A4 and 4x6 inch presets");
    }
    private static void testPrintCopiesPackOn4x6() {
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("jp-passport", 35, 45, 4)),
                "photo_4x6", 5, 3);
        check(layout.pages.size() == 1 && layout.totalCopies == 4
                && layout.pages.get(0).placements.size() == 4,
                "four 35x45 mm copies fit on one 4x6 sheet");
    }
    private static void testPrintMixedPhotoSizes() {
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(
                        new PrintLayoutSpec.Photo("passport", 35, 45, 2),
                        new PrintLayoutSpec.Photo("square", 51, 51, 2)),
                "a4", 5, 3);
        PrintLayoutSpec.Placement firstSquare = layout.pages.get(0).placements.get(2);
        check(layout.pages.size() == 1 && layout.totalCopies == 4
                && firstSquare.photoIndex == 1
                && firstSquare.widthMm == 51.0 && firstSquare.heightMm == 51.0,
                "mixed photo sizes retain their independent physical dimensions");
    }
    private static void testPrintA4Packing() {
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 12)),
                "a4", 5, 3);
        check(layout.pages.size() == 1 && layout.pages.get(0).placements.size() == 12,
                "twelve 35x45 mm copies fit on one A4 page");
    }
    private static void testPrintPagination() {
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 20)),
                "photo_4x6", 5, 3);
        check(layout.pages.size() == 4 && layout.totalCopies == 20
                && layout.pages.get(3).placements.size() == 2,
                "4x6 print layout paginates overflow deterministically");
    }
    private static void testPrintMarginsAndGap() {
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 2)),
                "a4", 8, 4);
        PrintLayoutSpec.Placement first = layout.pages.get(0).placements.get(0);
        PrintLayoutSpec.Placement second = layout.pages.get(0).placements.get(1);
        check(first.xMm == 8.0 && first.yMm == 8.0
                && Math.abs(second.xMm - first.rightMm() - 4.0) < 0.000001,
                "print layout honors page margin and horizontal gap");
    }
    private static void testPrintRejectsOversizedPhoto() {
        boolean rejected = false;
        try {
            PrintLayoutSpec.layout(
                    java.util.List.of(new PrintLayoutSpec.Photo("large", 100, 120, 1)),
                    "photo_4x6", 10, 3);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "print layout rejects photos larger than printable area");
    }
    private static void testPrintRejectsInvalidPhotoDimensions() {
        boolean rejected = false;
        try {
            PrintLayoutSpec.layout(
                    java.util.List.of(new PrintLayoutSpec.Photo("bad", Double.NaN, 45, 1)),
                    "a4", 5, 3);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "print layout rejects non-finite photo dimensions");
    }
    private static void testPrintRejectsInvalidCopyCount() {
        boolean rejected = false;
        try {
            PrintLayoutSpec.layout(
                    java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 21)),
                    "a4", 5, 3);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "print layout rejects copy counts above safety limit");
    }
    private static void testPrintRejectsTooManyPhotos() {
        boolean rejected = false;
        try {
            java.util.List<PrintLayoutSpec.Photo> photos = new java.util.ArrayList<>();
            for (int i = 0; i <= PrintLayoutSpec.MAX_PHOTOS; i++) {
                photos.add(new PrintLayoutSpec.Photo("id-" + i, 35, 45, 1));
            }
            PrintLayoutSpec.layout(photos, "a4", 5, 3);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "print layout rejects more than twenty source photos");
    }
    private static void testPrintRejectsTooManyPlacements() {
        boolean rejected = false;
        try {
            java.util.List<PrintLayoutSpec.Photo> photos = new java.util.ArrayList<>();
            for (int i = 0; i < PrintLayoutSpec.MAX_PHOTOS; i++) {
                photos.add(new PrintLayoutSpec.Photo("id-" + i, 20, 20, 20));
            }
            PrintLayoutSpec.layout(photos, "a4", 5, 3);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "print layout rejects more than three hundred placements");
    }
    private static void testPrintRejectsInvalidPaperGeometry() {
        boolean rejected = false;
        try {
            PrintLayoutSpec.layout(java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 1)),
                    (PrintLayoutSpec.PaperPreset) null, 5, 3);
        } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "print layout rejects invalid paper geometry");
    }
    private static void testPrintLayoutDeterministic() {
        java.util.List<PrintLayoutSpec.Photo> photos = java.util.List.of(
                new PrintLayoutSpec.Photo("a", 35, 45, 3),
                new PrintLayoutSpec.Photo("b", 51, 51, 2));
        PrintLayoutSpec.Layout first = PrintLayoutSpec.layout(photos, "a4", 5, 3);
        PrintLayoutSpec.Layout second = PrintLayoutSpec.layout(photos, "a4", 5, 3);
        PrintLayoutSpec.Placement a = first.pages.get(0).placements.get(4);
        PrintLayoutSpec.Placement b = second.pages.get(0).placements.get(4);
        check(first.pages.size() == second.pages.size()
                && a.photoIndex == b.photoIndex && a.copyNumber == b.copyNumber
                && a.xMm == b.xMm && a.yMm == b.yMm,
                "print layout is deterministic for identical inputs");
    }

    private static void testPrintCustomPaperFactory() {
        PrintLayoutSpec.PaperPreset paper = PrintLayoutSpec.customPaper("Receipt sheet", 180.0, 250.0);
        check("custom".equals(paper.id) && "Receipt sheet".equals(paper.label)
                && paper.widthMm == 180.0 && paper.heightMm == 250.0,
                "custom paper factory retains validated dimensions and label");
    }
    private static void testPrintCustomPaperLayout() {
        PrintLayoutSpec.PaperPreset paper = PrintLayoutSpec.customPaper("Custom", 180.0, 250.0);
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 8)),
                paper, 5, 3);
        check(layout.paper.widthMm == 180.0 && layout.paper.heightMm == 250.0
                && layout.totalCopies == 8 && !layout.pages.isEmpty(),
                "custom paper dimensions flow into the physical layout engine");
    }
    private static void testPrintCustomPaperRejectsBounds() {
        boolean rejected = false;
        try { PrintLayoutSpec.customPaper("Too narrow", 49.9, 100); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "custom paper rejects edges below 50 mm");
    }
    private static void testPrintMixedCopyCounts() {
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(
                        new PrintLayoutSpec.Photo("one", 35, 45, 1),
                        new PrintLayoutSpec.Photo("two", 35, 45, 3)),
                "a4", 5, 3);
        check(layout.totalCopies == 4
                && layout.pages.get(0).placements.get(0).photoIndex == 0
                && layout.pages.get(0).placements.get(1).photoIndex == 1
                && layout.pages.get(0).placements.get(3).copyNumber == 3,
                "each photo keeps its own independent copy count");
    }
    private static void testPrintLandscapeCustomPaper() {
        PrintLayoutSpec.PaperPreset paper = PrintLayoutSpec.customPaper("Landscape", 297, 210);
        PrintLayoutSpec.Layout layout = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 10)),
                paper, 5, 3);
        check(layout.paper.widthMm > layout.paper.heightMm
                && layout.pages.size() == 1,
                "custom landscape paper is supported");
    }
    private static void testPrintCustomPaperLabelFallback() {
        PrintLayoutSpec.PaperPreset paper = PrintLayoutSpec.customPaper("  ", 100, 150);
        check("自定义纸张".equals(paper.label),
                "custom paper uses a safe fallback label when blank");
    }
    private static void testPrintA5Preset() {
        PrintLayoutSpec.PaperPreset paper = PrintLayoutSpec.findPaper("a5");
        check(paper != null && paper.widthMm == 148.0 && paper.heightMm == 210.0,
                "A5 preset uses ISO 216 dimensions");
    }
    private static void testPrintLetterPreset() {
        PrintLayoutSpec.PaperPreset paper = PrintLayoutSpec.findPaper("letter");
        check(paper != null && Math.abs(paper.widthMm - 215.9) < 0.000001
                && Math.abs(paper.heightMm - 279.4) < 0.000001,
                "US Letter preset uses 8.5 by 11 inch dimensions");
    }
    private static void testPrintFiveBySevenPreset() {
        PrintLayoutSpec.PaperPreset paper = PrintLayoutSpec.findPaper("photo_5x7");
        check(paper != null && paper.widthMm == 127.0 && paper.heightMm == 177.8,
                "5x7 inch photo paper preset uses correct dimensions");
    }
    private static void testPrintCustomPaperRejectsNonFinite() {
        boolean rejected = false;
        try { PrintLayoutSpec.customPaper("NaN", Double.NaN, 150); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "custom paper rejects non-finite dimensions");
    }

    private static java.util.List<PrintLayoutSpec.ManualPlacement> manualCopies(
            PrintLayoutSpec.Layout layout) {
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = new java.util.ArrayList<>();
        for (PrintLayoutSpec.Page page : layout.pages) {
            for (PrintLayoutSpec.Placement p : page.placements) {
                edits.add(new PrintLayoutSpec.ManualPlacement(page.number, p.photoIndex,
                        p.copyNumber, p.xMm, p.yMm, p.widthMm, p.heightMm, 0));
            }
        }
        return edits;
    }
    private static void testPrintManualLayoutMovesPlacements() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 2)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement p = edits.get(0);
        edits.set(0, new PrintLayoutSpec.ManualPlacement(p.pageNumber, p.photoIndex,
                p.copyNumber, 60, 70, p.widthMm, p.heightMm, p.rotationDegrees));
        PrintLayoutSpec.Layout result = PrintLayoutSpec.manualLayout(base, edits);
        check(result.pages.get(0).placements.get(0).xMm == 60
                && result.pages.get(0).placements.get(0).yMm == 70,
                "manual layout preserves user-authored millimetre coordinates");
    }
    private static void testPrintManualLayoutRotatesPlacements() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 1)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement p = edits.get(0);
        edits.set(0, new PrintLayoutSpec.ManualPlacement(p.pageNumber, p.photoIndex,
                p.copyNumber, p.xMm, p.yMm, p.heightMm, p.widthMm, 90));
        PrintLayoutSpec.Placement result = PrintLayoutSpec.manualLayout(base, edits)
                .pages.get(0).placements.get(0);
        check(result.rotationDegrees == 90 && result.widthMm == 45 && result.heightMm == 35,
                "manual 90 degree rotation swaps physical bounding dimensions");
    }
    private static void testPrintManualLayoutRejectsBounds() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 1)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement p = edits.get(0);
        edits.set(0, new PrintLayoutSpec.ManualPlacement(p.pageNumber, p.photoIndex,
                p.copyNumber, 190, p.yMm, p.widthMm, p.heightMm, 0));
        boolean rejected = false;
        try { PrintLayoutSpec.manualLayout(base, edits); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "manual layout rejects placements outside printable margins");
    }
    private static void testPrintManualLayoutRejectsOverlap() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 2)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement a = edits.get(0);
        PrintLayoutSpec.ManualPlacement b = edits.get(1);
        edits.set(1, new PrintLayoutSpec.ManualPlacement(b.pageNumber, b.photoIndex,
                b.copyNumber, a.xMm, a.yMm, b.widthMm, b.heightMm, 0));
        boolean rejected = false;
        try { PrintLayoutSpec.manualLayout(base, edits); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "manual layout rejects overlapping photos");
    }
    private static void testPrintManualLayoutRejectsMissingCopies() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 2)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        edits.remove(edits.size() - 1);
        boolean rejected = false;
        try { PrintLayoutSpec.manualLayout(base, edits); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "manual layout rejects missing photo copies");
    }
    private static void testPrintManualLayoutRejectsDuplicates() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 2)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement first = edits.get(0);
        PrintLayoutSpec.ManualPlacement second = edits.get(1);
        edits.set(1, new PrintLayoutSpec.ManualPlacement(second.pageNumber, first.photoIndex,
                first.copyNumber, second.xMm, second.yMm, second.widthMm, second.heightMm, 0));
        boolean rejected = false;
        try { PrintLayoutSpec.manualLayout(base, edits); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "manual layout rejects duplicate photo copies");
    }
    private static void testPrintManualLayoutRejectsInvalidRotation() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 1)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement p = edits.get(0);
        edits.set(0, new PrintLayoutSpec.ManualPlacement(p.pageNumber, p.photoIndex,
                p.copyNumber, p.xMm, p.yMm, p.widthMm, p.heightMm, 45));
        boolean rejected = false;
        try { PrintLayoutSpec.manualLayout(base, edits); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "manual layout rejects unsupported rotation angles");
    }
    private static void testPrintManualLayoutRejectsExcessiveScale() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 1)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement p = edits.get(0);
        edits.set(0, new PrintLayoutSpec.ManualPlacement(p.pageNumber, p.photoIndex,
                p.copyNumber, p.xMm, p.yMm, 105, 135, 0));
        boolean rejected = false;
        try { PrintLayoutSpec.manualLayout(base, edits); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "manual layout rejects scale above 200 percent");
    }
    private static void testPrintManualLayoutAcceptsMaximumScale() {
        PrintLayoutSpec.Layout base = PrintLayoutSpec.layout(
                java.util.List.of(new PrintLayoutSpec.Photo("id", 35, 45, 1)), "a4", 5, 3);
        java.util.List<PrintLayoutSpec.ManualPlacement> edits = manualCopies(base);
        PrintLayoutSpec.ManualPlacement p = edits.get(0);
        edits.set(0, new PrintLayoutSpec.ManualPlacement(p.pageNumber, p.photoIndex,
                p.copyNumber, p.xMm, p.yMm, 70, 90, 0));
        PrintLayoutSpec.Layout result = PrintLayoutSpec.manualLayout(base, edits);
        check(result.pages.get(0).placements.get(0).widthMm == 70
                && result.pages.get(0).placements.get(0).heightMm == 90,
                "manual layout accepts exact 200 percent scale");
    }

}