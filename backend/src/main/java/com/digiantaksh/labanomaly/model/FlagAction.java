package com.digiantaksh.labanomaly.model;

/** What an instrument/result flag code does to a sample when it is present. */
public enum FlagAction {
    /** Sample is unusable: skip Tier 1 range checks entirely and exclude from trend. */
    HARD_EXCLUDE,
    /** Sample still gets Tier 1 range checks, but is excluded from the Tier 2 trend pool. */
    SOFT_EXCLUDE_TREND,
    /** Recorded in the audit trail, but changes nothing about how the sample is processed. */
    INFO;

    public static FlagAction parse(String raw) {
        if (raw == null || raw.isBlank()) return INFO;
        return switch (raw.trim().toUpperCase()) {
            case "HARD_EXCLUDE" -> HARD_EXCLUDE;
            case "SOFT_EXCLUDE_TREND" -> SOFT_EXCLUDE_TREND;
            default -> INFO;
        };
    }
}
