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
        System.out.println("CORE_TESTS: " + passed + "/8 passed");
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
}
