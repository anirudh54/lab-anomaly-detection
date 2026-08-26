package com.digiantaksh.labanomaly.rules;

import java.util.List;

/**
 * What the instrument-flag gate concluded about one sample.
 *
 * @param hardExcluded    the sample is unusable: skip Tier 1 range checks and exclude from trend
 * @param trendExcluded   the sample stays in Tier 1 but must not enter the Tier 2 trend pool
 * @param triggeredCodes  the flag codes that drove the decision, for the audit detail
 */
public record GatingDecision(boolean hardExcluded, boolean trendExcluded, List<String> triggeredCodes) {

    public GatingDecision {
        triggeredCodes = triggeredCodes == null ? List.of() : List.copyOf(triggeredCodes);
    }

    public static GatingDecision clear() {
        return new GatingDecision(false, false, List.of());
    }

    public boolean eligibleForTrend() {
        return !hardExcluded && !trendExcluded;
    }
}
