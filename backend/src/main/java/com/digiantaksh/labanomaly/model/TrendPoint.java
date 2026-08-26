package com.digiantaksh.labanomaly.model;

import java.time.Instant;

/**
 * One eligible patient result after demographic normalization, pooled per test in
 * {@code data/trend/&lt;TEST&gt;.csv}. {@code normalizedValue} is in trend space (a plain ratio for
 * LINEAR tests, a log-ratio for LOG tests). Only samples whose raw value passed the truncation
 * limits in {@link TrendConfig} reach this ledger at all.
 */
public record TrendPoint(
        String pointId,
        String batchId,
        String sampleId,
        String testCode,
        String instrumentId,
        String reagentLot,
        double rawValue,
        double normalizedValue,
        String stratumKey,
        Instant observedAt,
        Instant createdAt) {
}
