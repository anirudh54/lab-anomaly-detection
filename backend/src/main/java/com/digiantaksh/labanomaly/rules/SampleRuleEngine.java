package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.ReferenceRangeStore;
import com.digiantaksh.labanomaly.model.ReferenceRange;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Tier;

import java.util.Optional;

/**
 * Tier 1: deterministic per-sample range checks, stratified by test + age + sex.
 *
 * <p>Two ranges are configured per stratum and each applies to the condition it is named for:
 * the repeat range to results produced by a repeat run, the dilution range to diluted results. A
 * sample that is neither repeated nor diluted has no Tier 1 range to check against and records a
 * SKIP saying so, rather than being silently passed.
 *
 * <p><strong>Missing DOB is confirmed policy, not a gap.</strong> Without a date of birth the
 * sample cannot be assigned to an age stratum, so the stratified check is skipped and flagged
 * rather than falling back to a default unstratified range — a wrong range is worse than an
 * explicit "could not check".
 */
public final class SampleRuleEngine {

    private final ReferenceRangeStore referenceRanges;

    public SampleRuleEngine(ReferenceRangeStore referenceRanges) {
        this.referenceRanges = referenceRanges;
    }

    /**
     * Runs Tier 1 for one sample.
     *
     * @param gating the gate's verdict; a hard-excluded sample is not range-checked at all
     */
    public void evaluate(SampleResult sample, GatingDecision gating, EvaluationSink sink) {
        String id = sample.sampleId();
        String test = sample.testCode();

        if (gating.hardExcluded()) {
            sink.skip(id, test, RuleCodes.REPEAT_RANGE,
                    "sample hard-excluded by instrument flag " + String.join(";", gating.triggeredCodes()));
            return;
        }

        if (!sample.hasDateOfBirth()) {
            sink.fail(id, test, Tier.TIER1, RuleCodes.MISSING_DOB, Severity.WARNING,
                    "Missing date of birth: stratified range check skipped per policy "
                            + "(no fallback to an unstratified range)",
                    sample.value(), null, null, sample.instrumentId());
            return;
        }

        int age = sample.ageYears();
        Optional<ReferenceRange> found = referenceRanges.findFor(test, age, sample.sex());
        if (found.isEmpty()) {
            sink.skip(id, test, RuleCodes.NO_REFERENCE_RANGE,
                    "no active reference range configured for test=" + test
                            + " age=" + age + " sex=" + sample.sex());
            return;
        }

        ReferenceRange range = found.get();
        boolean checked = false;

        if (sample.isRepeat()) {
            checked = true;
            checkRange(sample, sink, RuleCodes.REPEAT_RANGE, "repeat",
                    range.repeatLow(), range.repeatHigh(), range, age);
        }
        if (sample.isDiluted()) {
            checked = true;
            checkRange(sample, sink, RuleCodes.DILUTION_RANGE, "dilution",
                    range.dilutionLow(), range.dilutionHigh(), range, age);
        }

        if (!checked) {
            sink.skip(id, test, RuleCodes.REPEAT_RANGE,
                    "neither a repeat (repeat_count=" + sample.repeatCount()
                            + ") nor a diluted result (dilution_factor=" + sample.dilutionFactor()
                            + ") — no Tier 1 range applies");
        }
    }

    private void checkRange(SampleResult sample, EvaluationSink sink, String ruleCode, String label,
                            double low, double high, ReferenceRange range, int age) {
        String id = sample.sampleId();
        String test = sample.testCode();
        double value = sample.value();

        if (Double.isNaN(value)) {
            sink.skip(id, test, ruleCode, "no numeric result to check");
            return;
        }

        String stratum = "stratum[" + range.sex() + " " + range.ageMinYears() + "-" + range.ageMaxYears()
                + "] age=" + age;

        if (value < low || value > high) {
            sink.fail(id, test, Tier.TIER1, ruleCode, Severity.CRITICAL,
                    String.format("%s %s of %s outside %s range [%s, %s] for %s",
                            test, label, trim(value), label, trim(low), trim(high), stratum),
                    value, low, high, sample.instrumentId());
        } else {
            sink.pass(id, test, ruleCode,
                    String.format("%s within %s range [%s, %s] for %s",
                            trim(value), label, trim(low), trim(high), stratum));
        }
    }

    private static String trim(double v) {
        if (Double.isInfinite(v)) return v > 0 ? "+inf" : "-inf";
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.valueOf((long) v);
        return String.format("%.4g", v);
    }
}
