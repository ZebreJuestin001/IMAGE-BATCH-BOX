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
        System.out.println("CORE_TESTS: " + passed + "/27 passed");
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

}