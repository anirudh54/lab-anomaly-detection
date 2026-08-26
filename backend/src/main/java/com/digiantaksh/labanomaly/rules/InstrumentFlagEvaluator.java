package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.InstrumentFlagPolicyStore;
import com.digiantaksh.labanomaly.model.FlagAction;
import com.digiantaksh.labanomaly.model.InstrumentFlagPolicy;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.Tier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The gate that runs before Tier 1.
 *
 * <p>Instrument and result flags (clot, QNS, haemolysis, ...) decide whether a sample is worth
 * range-checking at all, and whether it may contribute to the Tier 2 patient-value pool. Running
 * this first is what stops a known-unusable sample from generating a misleading range violation.
 *
 * <p>An unrecognised flag code is recorded in the audit trail and otherwise ignored — an
 * instrument emitting a code nobody has configured is a config gap, not grounds to discard a
 * patient result.
 */
public final class InstrumentFlagEvaluator {

    private final InstrumentFlagPolicyStore policies;

    public InstrumentFlagEvaluator(InstrumentFlagPolicyStore policies) {
        this.policies = policies;
    }

    public GatingDecision evaluate(SampleResult sample, EvaluationSink sink) {
        List<String> codes = sample.instrumentFlags();
        if (codes.isEmpty()) {
            sink.pass(sample.sampleId(), sample.testCode(), RuleCodes.INSTRUMENT_FLAG, "no instrument flags");
            return GatingDecision.clear();
        }

        boolean hardExcluded = false;
        boolean trendExcluded = false;
        List<String> triggered = new ArrayList<>();

        for (String code : codes) {
            Optional<InstrumentFlagPolicy> found = policies.findByCode(code);
            if (found.isEmpty()) {
                sink.skip(sample.sampleId(), sample.testCode(), RuleCodes.INSTRUMENT_FLAG,
                        "unrecognised instrument flag '" + code + "' — no policy configured, sample not gated");
                continue;
            }

            InstrumentFlagPolicy policy = found.get();
            triggered.add(policy.flagCode());
            String description = policy.description() == null || policy.description().isBlank()
                    ? policy.flagCode() : policy.description();

            switch (policy.action()) {
                case HARD_EXCLUDE -> {
                    hardExcluded = true;
                    trendExcluded = true;
                    raiseOrNote(sample, sink, policy,
                            "Sample excluded: " + description + " (" + policy.flagCode() + ")");
                }
                case SOFT_EXCLUDE_TREND -> {
                    trendExcluded = true;
                    raiseOrNote(sample, sink, policy,
                            "Excluded from trend only: " + description + " (" + policy.flagCode() + ")");
                }
                case INFO -> sink.pass(sample.sampleId(), sample.testCode(), RuleCodes.INSTRUMENT_FLAG,
                        "informational flag " + policy.flagCode() + " — " + description);
            }
        }

        return new GatingDecision(hardExcluded, trendExcluded, triggered);
    }

    private void raiseOrNote(SampleResult sample, EvaluationSink sink,
                             InstrumentFlagPolicy policy, String message) {
        if (policy.raiseFlag()) {
            sink.fail(sample.sampleId(), sample.testCode(), Tier.TIER1, RuleCodes.INSTRUMENT_FLAG,
                    policy.severity(), message, sample.value(), null, null, sample.instrumentId());
        } else {
            sink.failSilently(sample.sampleId(), sample.testCode(), RuleCodes.INSTRUMENT_FLAG, message);
        }
    }
}
