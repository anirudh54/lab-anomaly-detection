package com.digiantaksh.labanomaly.model;

import java.time.Instant;

/** One QC row from a batch file, evaluated by the Westgard multirule engine. */
public record QcResult(
        String qcId,
        String testCode,
        double value,
        String level,
        String instrumentId,
        String reagentLot,
        Instant timestamp) {
}
