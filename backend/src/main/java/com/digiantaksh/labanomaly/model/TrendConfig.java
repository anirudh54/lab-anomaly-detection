package com.digiantaksh.labanomaly.model;

/**
 * Per-test Tier 2 trend settings.
 *
 * <p>{@code minWindowVolume} is the number of eligible patient results required before the
 * evaluator will render a verdict at all — below it the evaluator records a SKIP with reason
 * "insufficient volume" rather than guessing from a thin window.
 *
 * <p>{@code ewmaLambda} is carried through from config but is <em>not</em> consumed by the
 * evaluator or the tuner yet; tuning it properly needs a sequential simulation that
 * {@code ArlSimulator} deliberately does not model.
 */
public record TrendConfig(
        String id,
        String testCode,
        Transform transform,
        TruncationType truncationType,
        double truncationLow,
        double truncationHigh,
        int windowSize,
        int minWindowVolume,
        double ewmaLambda,
        boolean active) {
}
