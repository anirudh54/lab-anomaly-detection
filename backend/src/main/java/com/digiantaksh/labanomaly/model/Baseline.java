package com.digiantaksh.labanomaly.model;

import java.time.Instant;

/**
 * A versioned trend control limit for one test + instrument + reagent lot.
 *
 * <p>Baselines are append-only: {@code BaselineTuner} never edits an existing row, it appends a
 * new one with a later {@code effectiveFrom} that supersedes it, so the full version history
 * stays in the ledger for audit purposes.
 *
 * @param center    centre of the normalized trend distribution (in trend space)
 * @param sigma     dispersion of the normalized trend distribution (in trend space)
 * @param controlLimitZ validated control-limit multiplier applied to the standard error
 * @param arl0      estimated in-control average run length at {@code controlLimitZ}
 * @param arl1      estimated out-of-control ARL against {@code detectBias}
 * @param detectBias the clinically meaningful bias ARL1 was estimated against (e.g. 0.08 = 8%)
 */
public record Baseline(
        String baselineId,
        String testCode,
        String instrumentId,
        String reagentLot,
        double center,
        double sigma,
        double controlLimitZ,
        int windowSize,
        double arl0,
        double arl1,
        double detectBias,
        String method,
        Instant effectiveFrom,
        Instant createdAt,
        String source) {
}
