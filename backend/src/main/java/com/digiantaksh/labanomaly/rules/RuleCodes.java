package com.digiantaksh.labanomaly.rules;

/** Stable rule identifiers. These end up in the audit trail and in flags, so they do not change. */
public final class RuleCodes {

    private RuleCodes() {}

    // Gating (runs before Tier 1)
    public static final String INSTRUMENT_FLAG = "INSTRUMENT_FLAG";

    // Tier 1 — per sample
    public static final String REPEAT_RANGE = "TIER1_REPEAT_RANGE";
    public static final String DILUTION_RANGE = "TIER1_DILUTION_RANGE";
    public static final String MISSING_DOB = "TIER1_MISSING_DOB";
    public static final String NO_REFERENCE_RANGE = "TIER1_NO_REFERENCE_RANGE";

    // Tier 2 — QC (Westgard multirule)
    public static final String QC_1_2S = "QC_1_2S";
    public static final String QC_1_3S = "QC_1_3S";
    public static final String QC_2_2S = "QC_2_2S";
    public static final String QC_R_4S = "QC_R_4S";
    public static final String QC_4_1S = "QC_4_1S";
    public static final String QC_10X = "QC_10X";
    public static final String QC_NO_TARGET = "QC_NO_TARGET";

    // Tier 2 — patient-based trend
    public static final String TREND_NORMALIZE = "TREND_NORMALIZE";
    public static final String TREND_SHIFT = "TREND_SHIFT";
}
