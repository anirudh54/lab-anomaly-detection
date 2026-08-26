package com.digiantaksh.labanomaly.model;

/**
 * The demographic normalization reference used by Tier 2.
 *
 * <p>Patient values are divided by {@code referenceMedian} for their stratum before entering the
 * trend pool, so that a batch whose age/sex mix differs from the last one does not masquerade as
 * instrument drift. {@code referenceSd} is carried for reference but the runtime evaluator takes
 * its dispersion from the tuned {@link Baseline}, not from here.
 *
 * <p>{@code ageMinYears}/{@code ageMaxYears} are inclusive-low, exclusive-high.
 */
public record StratumReference(
        String id,
        String testCode,
        String sex,
        int ageMinYears,
        int ageMaxYears,
        double referenceMedian,
        double referenceSd,
        String source,
        boolean active) {

    public boolean covers(String test, int ageYears, Sex patientSex) {
        return testCode.equalsIgnoreCase(test)
                && ageYears >= ageMinYears
                && ageYears < ageMaxYears
                && patientSex.matches(sex);
    }

    public String stratumKey() {
        return testCode + "|" + (sex == null || sex.isBlank() ? "ANY" : sex) + "|" + ageMinYears + "-" + ageMaxYears;
    }
}
