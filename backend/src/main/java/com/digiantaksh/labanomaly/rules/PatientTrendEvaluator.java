package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.Baseline;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Tier;
import com.digiantaksh.labanomaly.model.Transform;
import com.digiantaksh.labanomaly.model.TrendConfig;
import com.digiantaksh.labanomaly.model.TrendPoint;

import java.util.List;
import java.util.Optional;

/**
 * Tier 2, part two: patient-based moving statistics over the normalized value pool.
 *
 * <p>Where Westgard watches dedicated QC material a few times a run, this watches the patient
 * results themselves — far more data, and sensitive to drift that appears between QC events. The
 * comparison is a trailing window mean against the tuned {@link Baseline} centre, with the
 * control limit expressed as {@code Z} standard errors so that the window size and the limit stay
 * consistent with each other.
 *
 * <p><strong>Volume gate.</strong> Below {@code minWindowVolume} eligible results the evaluator
 * renders no verdict at all and records a SKIP with reason "insufficient volume". A thin window
 * has a standard error wide enough that it would neither detect real drift nor stay quiet on
 * noise, and a confident-looking verdict from one is worse than an explicit abstention.
 *
 * <p>{@code ewma_lambda} in the config is deliberately not consumed here: tuning it properly
 * needs a sequential simulation that {@code ArlSimulator} does not model, so applying it with an
 * untuned constant would produce a control limit that means nothing.
 */
public final class PatientTrendEvaluator {

    private final DataContext data;

    public PatientTrendEvaluator(DataContext data) {
        this.data = data;
    }

    /**
     * Evaluates the trailing pool for one test.
     *
     * @param instrumentId the instrument the batch attributed this test to, used to select the
     *                     baseline in force
     */
    public void evaluate(String testCode, String instrumentId, String reagentLot, EvaluationSink sink) {
        String subject = testCode + "@" + instrumentId;

        Optional<TrendConfig> configOpt = data.trendConfigs().findFor(testCode);
        if (configOpt.isEmpty()) {
            sink.skip(subject, testCode, RuleCodes.TREND_SHIFT,
                    "no active trend config for test " + testCode);
            return;
        }
        TrendConfig config = configOpt.get();

        List<TrendPoint> window = data.trendLedger(testCode).readLastN(config.windowSize());
        if (window.size() < config.minWindowVolume()) {
            sink.skip(subject, testCode, RuleCodes.TREND_SHIFT,
                    "insufficient volume: " + window.size() + " of " + config.minWindowVolume()
                            + " eligible patient results required before a trend verdict is rendered");
            return;
        }

        Optional<Baseline> baselineOpt = data.currentBaseline(testCode, instrumentId, reagentLot);
        if (baselineOpt.isEmpty()) {
            sink.skip(subject, testCode, RuleCodes.TREND_SHIFT,
                    "no baseline in force for test=" + testCode + " instrument=" + instrumentId
                            + " lot=" + reagentLot + " — run BaselineTuner before trend evaluation");
            return;
        }
        Baseline baseline = baselineOpt.get();

        if (!(baseline.sigma() > 0)) {
            sink.skip(subject, testCode, RuleCodes.TREND_SHIFT,
                    "baseline " + baseline.baselineId() + " has a non-positive sigma — cannot form a control limit");
            return;
        }

        int n = window.size();
        double mean = window.stream().mapToDouble(TrendPoint::normalizedValue).average().orElse(Double.NaN);
        double standardError = baseline.sigma() / Math.sqrt(n);
        double limit = baseline.controlLimitZ() * standardError;
        double delta = mean - baseline.center();
        double zObserved = delta / standardError;

        if (Math.abs(delta) > limit) {
            String direction = delta > 0 ? "high" : "low";
            sink.fail(subject, testCode, Tier.TIER2, RuleCodes.TREND_SHIFT, Severity.CRITICAL,
                    String.format("Patient trend shifted %s: window mean %.4f over %d results is %.2f SE "
                                    + "from baseline centre %.4f (limit %.2f SE, baseline %s)%s",
                            direction, mean, n, zObserved, baseline.center(),
                            baseline.controlLimitZ(), baseline.baselineId(), biasHint(config, delta)),
                    mean, baseline.center() - limit, baseline.center() + limit, instrumentId);
        } else {
            sink.pass(subject, testCode, RuleCodes.TREND_SHIFT,
                    String.format("window mean %.4f over %d results is %.2f SE from baseline centre %.4f "
                                    + "(limit %.2f SE)",
                            mean, n, zObserved, baseline.center(), baseline.controlLimitZ()));
        }
    }

    /**
     * Expresses the observed shift as an approximate proportional bias, which is the form a
     * reviewer can act on. For LOG tests the log-ratio shift converts directly; for LINEAR tests
     * the pool is already a ratio to the stratum median.
     */
    private String biasHint(TrendConfig config, double delta) {
        double bias = config.transform() == Transform.LOG ? Math.expm1(delta) : delta;
        return String.format(" — approximately %+.1f%% bias", bias * 100.0);
    }
}
