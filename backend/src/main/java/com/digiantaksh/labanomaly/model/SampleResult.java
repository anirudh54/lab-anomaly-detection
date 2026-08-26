package com.digiantaksh.labanomaly.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.List;

/**
 * One patient sample row from a batch file.
 *
 * <p>{@code dateOfBirth} is nullable: a missing DOB is a real, expected input condition. Per
 * confirmed policy it causes the stratified Tier 1 range check to be skipped and flagged, rather
 * than falling back to a default unstratified range, and excludes the sample from trend.
 */
public record SampleResult(
        String sampleId,
        String testCode,
        double value,
        int repeatCount,
        double dilutionFactor,
        String instrumentId,
        String reagentLot,
        LocalDate dateOfBirth,
        Sex sex,
        List<String> instrumentFlags,
        Instant timestamp) {

    public SampleResult {
        instrumentFlags = instrumentFlags == null ? List.of() : List.copyOf(instrumentFlags);
        sex = sex == null ? Sex.UNKNOWN : sex;
    }

    public boolean hasDateOfBirth() {
        return dateOfBirth != null;
    }

    /** Age in whole years at collection time, or -1 when DOB is absent. */
    public int ageYears() {
        if (dateOfBirth == null) return -1;
        LocalDate at = (timestamp == null ? Instant.now() : timestamp).atZone(ZoneOffset.UTC).toLocalDate();
        return Period.between(dateOfBirth, at).getYears();
    }

    /** True when the result was produced by a repeat run and so falls under the repeat range. */
    public boolean isRepeat() {
        return repeatCount > 1;
    }

    /** True when the result was diluted and so falls under the dilution range. */
    public boolean isDiluted() {
        return dilutionFactor > 1.0d;
    }
}
