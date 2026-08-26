package com.digiantaksh.labanomaly.model;

/** Assigned mean/SD for one QC material level, used to convert QC values into z-scores. */
public record QcTarget(
        String id,
        String testCode,
        String instrumentId,
        String level,
        String reagentLot,
        double targetMean,
        double targetSd,
        boolean active) {
}
