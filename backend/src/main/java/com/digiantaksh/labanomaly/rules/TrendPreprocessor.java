package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.StratumReferenceStore;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.StratumReference;
import com.digiantaksh.labanomaly.model.Transform;
import com.digiantaksh.labanomaly.model.TrendConfig;
import com.digiantaksh.labanomaly.model.TrendPoint;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Turns an eligible patient result into a point in trend space.
 *
 * <p>The problem this solves: a batch weighted towards, say, elderly female patients has a
 * different expected value distribution from one weighted towards young men, and without
 * correction that difference looks exactly like instrument drift. Dividing each value by the
 * median for its own demographic stratum removes the case-mix component, so what is left moves
 * only when the analytical process moves.
 *
 * <p>Order of operations, and why:
 * <ol>
 *   <li><b>Eligibility</b> — hard- or soft-excluded samples and samples with no DOB never enter
 *       the pool. A sample with no DOB cannot be assigned a stratum, so it cannot be normalized.</li>
 *   <li><b>Truncation</b> — values outside the configured limits are <em>excluded</em>, not
 *       clamped. Truncation exists to keep frankly pathological results from dominating the
 *       pool; clamping them to the limit would still let their weight through.</li>
 *   <li><b>Normalization</b> — ratio to the stratum median, then a log for LOG-transform tests,
 *       which is what makes a proportional bias additive and the pool roughly symmetric.</li>
 * </ol>
 *
 * <p>This class is deliberately usable outside the pipeline: {@code BaselineTuner} runs historical
 * characterization data through the very same method, so a tuned control limit describes the same
 * quantity the runtime evaluator will later measure.
 */
public final class TrendPreprocessor {

    /**
     * Outcome of normalizing one sample.
     *
     * @param included        whether the sample entered the pool
     * @param normalizedValue value in trend space; meaningless when {@code included} is false
     * @param stratumKey      the stratum the value was normalized against
     * @param reason          why it was excluded, or a description of the normalization applied
     */
    public record Normalization(boolean included, double normalizedValue, String stratumKey, String reason) {

        public static Normalization included(double value, String stratumKey, String reason) {
            return new Normalization(true, value, stratumKey, reason);
        }

        public static Normalization excluded(String reason) {
            return new Normalization(false, Double.NaN, "", reason);
        }
    }

    private final StratumReferenceStore stratumReferences;

    public TrendPreprocessor(StratumReferenceStore stratumReferences) {
        this.stratumReferences = stratumReferences;
    }

    /**
     * Normalizes one sample into trend space, assuming eligibility has already been decided.
     *
     * @param gating the gate's verdict, or {@link GatingDecision#clear()} when running over
     *               historical characterization data that carries no instrument flags
     */
    public Normalization normalize(SampleResult sample, TrendConfig config, GatingDecision gating) {
        if (gating != null && !gating.eligibleForTrend()) {
            String why = gating.hardExcluded() ? "sample hard-excluded" : "sample excluded from trend";
            return Normalization.excluded(why + " by instrument flag "
                    + String.join(";", gating.triggeredCodes()));
        }

        double value = sample.value();
        if (Double.isNaN(value)) {
            return Normalization.excluded("no numeric result");
        }

        if (!sample.hasDateOfBirth()) {
            return Normalization.excluded(
                    "missing date of birth — cannot assign a demographic stratum, excluded per policy");
        }

        if (value < config.truncationLow() || value > config.truncationHigh()) {
            return Normalization.excluded(String.format(
                    "raw value %.4g outside truncation limits [%.4g, %.4g]",
                    value, config.truncationLow(), config.truncationHigh()));
        }

        int age = sample.ageYears();
        Optional<StratumReference> found = stratumReferences.findFor(sample.testCode(), age, sample.sex());
        if (found.isEmpty()) {
            return Normalization.excluded("no stratum reference configured for test=" + sample.testCode()
                    + " age=" + age + " sex=" + sample.sex());
        }

        StratumReference stratum = found.get();
        double median = stratum.referenceMedian();
        if (!(median > 0)) {
            return Normalization.excluded("stratum " + stratum.stratumKey()
                    + " has a non-positive reference median — cannot normalize");
        }

        double ratio = value / median;
        double normalized;
        if (config.transform() == Transform.LOG) {
            if (ratio <= 0) {
                return Normalization.excluded("non-positive ratio cannot be log-transformed");
            }
            normalized = Math.log(ratio);
        } else {
            normalized = ratio;
        }

        return Normalization.included(normalized, stratum.stratumKey(), String.format(
                "%.4g / stratum median %.4g = %.4f (%s)", value, median, normalized, config.transform()));
    }

    /** Builds the ledger row for an included normalization. */
    public TrendPoint toPoint(SampleResult sample, Normalization normalization, String batchId) {
        return new TrendPoint(
                "TRP-" + UUID.randomUUID().toString().substring(0, 8),
                batchId,
                sample.sampleId(),
                sample.testCode(),
                sample.instrumentId(),
                sample.reagentLot(),
                sample.value(),
                normalization.normalizedValue(),
                normalization.stratumKey(),
                sample.timestamp() == null ? Instant.now() : sample.timestamp(),
                Instant.now());
    }
}
