package com.digiantaksh.labanomaly.model;

import java.time.Instant;

/**
 * One trailing QC observation, pooled per test + instrument + level in
 * {@code data/qc_history/}. {@code zScore} is relative to the {@link QcTarget} in force when the
 * point was written, which is what Westgard's multi-point rules operate on.
 */
public record QcPoint(
        String pointId,
        String batchId,
        String qcId,
        String testCode,
        String instrumentId,
        String level,
        String reagentLot,
        double value,
        double zScore,
        Instant observedAt,
        Instant createdAt) {
}
