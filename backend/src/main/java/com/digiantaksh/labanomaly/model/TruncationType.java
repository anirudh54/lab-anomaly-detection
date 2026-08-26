package com.digiantaksh.labanomaly.model;

/**
 * How {@code truncation_low}/{@code truncation_high} in a {@link TrendConfig} should be read.
 *
 * <p>NOTE: {@link #PERCENTILE} is currently treated identically to {@link #ABSOLUTE} — resolve
 * percentile cutoffs to absolute values offline during characterization. This is a known
 * placeholder, documented in the project readme.
 */
public enum TruncationType {
    ABSOLUTE, PERCENTILE;

    public static TruncationType parse(String raw) {
        if (raw == null || raw.isBlank()) return ABSOLUTE;
        return "PERCENTILE".equalsIgnoreCase(raw.trim()) ? PERCENTILE : ABSOLUTE;
    }
}
