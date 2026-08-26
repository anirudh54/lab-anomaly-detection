package com.digiantaksh.labanomaly.model;

import java.time.Instant;

/**
 * An anomaly raised by either tier. Immutable once written to {@code data/flags/flags_log.csv};
 * reviewer decisions live separately in {@code data/flag_reviews/} and link back by {@code flagId}.
 */
public record Flag(
        String flagId,
        String batchId,
        String subjectId,
        String testCode,
        Tier tier,
        String ruleCode,
        Severity severity,
        String message,
        Double observedValue,
        Double expectedLow,
        Double expectedHigh,
        String instrumentId,
        Instant createdAt) {
}
