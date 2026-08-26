package com.digiantaksh.labanomaly.model;

/**
 * What one instrument/result flag code means. This is the gate that runs before Tier 1: a
 * HARD_EXCLUDE code (clot, QNS, ...) takes the sample out of range checking entirely, a
 * SOFT_EXCLUDE_TREND code leaves Tier 1 intact but keeps the sample out of the trend pool.
 */
public record InstrumentFlagPolicy(
        String id,
        String flagCode,
        String description,
        FlagAction action,
        boolean raiseFlag,
        Severity severity,
        boolean active) {
}
