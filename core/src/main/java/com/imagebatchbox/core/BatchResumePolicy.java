package com.imagebatchbox.core;

/** Pure policy for recovering a persisted batch after process death. */
public final class BatchResumePolicy {
    private BatchResumePolicy() {}

    public static String normalizeAfterRestart(String status) {
        if (status == null) return "QUEUED";
        return "PROCESSING".equals(status) ? "FAILED" : status;
    }

    public static boolean shouldRetry(String status) {
        return status == null || !"SUCCEEDED".equals(status);
    }
}
