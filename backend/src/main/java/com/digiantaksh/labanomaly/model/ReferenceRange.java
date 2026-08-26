package com.digiantaksh.labanomaly.model;

/**
 * A Tier 1 acceptable-value range, stratified by test + age band + sex.
 *
 * <p>Two ranges are carried per stratum: {@code repeat*} applies to results produced by a repeat
 * run ({@code repeat_count > 1}), {@code dilution*} to diluted results ({@code dilution_factor > 1}).
 * A sample that is neither repeated nor diluted has no Tier 1 range check to apply.
 *
 * <p>{@code ageMinYears}/{@code ageMaxYears} are inclusive-low, exclusive-high.
 */
public record ReferenceRange(
        String id,
        String testCode,
        String sex,
        int ageMinYears,
        int ageMaxYears,
        double repeatLow,
        double repeatHigh,
        double dilutionLow,
        double dilutionHigh,
        String unit,
        boolean active) {

    public boolean covers(String test, int ageYears, Sex patientSex) {
        return testCode.equalsIgnoreCase(test)
                && ageYears >= ageMinYears
                && ageYears < ageMaxYears
                && patientSex.matches(sex);
    }
}
