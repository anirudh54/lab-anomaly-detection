package com.digiantaksh.labanomaly.tuning;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.io.BatchData;
import com.digiantaksh.labanomaly.io.BatchFileReader;
import com.digiantaksh.labanomaly.model.Baseline;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.TrendConfig;
import com.digiantaksh.labanomaly.rules.GatingDecision;
import com.digiantaksh.labanomaly.rules.TrendPreprocessor;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs the whole tuning loop: characterization data in, a new appended {@link Baseline} out.
 *
 * <p>Shared by the {@code BaselineTuner} CLI and the {@code POST /api/tuning/baselines} endpoint,
 * so the two produce identical baselines from identical inputs.
 *
 * <p>The characterization data is deliberately pushed through the same
 * {@link TrendPreprocessor} the runtime pipeline uses. That is the point of the exercise: a
 * control limit is only meaningful if it was validated against the same quantity the evaluator
 * will later measure, with the same stratum normalization, the same transform and the same
 * truncation applied.
 */
public final class BaselineTuningService {

    /** Bootstrap draws per operating point. High enough to resolve an ARL0 of several hundred. */
    public static final int DEFAULT_ITERATIONS = 200_000;

    /** Target in-control run length: roughly one nuisance alarm per 500 batches. */
    public static final double DEFAULT_TARGET_ARL0 = 500.0;

    /** Outcome of one tuning run, including the diagnostics a reviewer needs to judge it. */
    public record TuningReport(
            Baseline baseline,
            int rowsRead,
            int pooledValues,
            int excludedValues,
            Map<String, Integer> exclusionReasons,
            double targetArl0,
            Path ledgerPath) {
    }

    private final DataContext data;
    private final BatchFileReader reader = new BatchFileReader();
    private final ArlSimulator simulator = new ArlSimulator();

    public BaselineTuningService(DataContext data) {
        this.data = data;
    }

    public TuningReport tuneFromFile(Path characterizationFile, String testCode, String instrumentId,
                                     String reagentLot, double detectBias) {
        BatchData batch = reader.read(characterizationFile, "CHARACTERIZATION");
        return tune(batch.samples(), testCode, instrumentId, reagentLot, detectBias,
                characterizationFile.getFileName().toString());
    }

    public TuningReport tuneFromStream(InputStream in, String originalName, String testCode,
                                       String instrumentId, String reagentLot, double detectBias) {
        BatchData batch = reader.read(in, originalName, "CHARACTERIZATION");
        return tune(batch.samples(), testCode, instrumentId, reagentLot, detectBias, originalName);
    }

    public TuningReport tune(List<SampleResult> samples, String testCode, String instrumentId,
                             String reagentLot, double detectBias, String sourceName) {
        data.initialize();

        TrendConfig config = data.trendConfigs().findFor(testCode).orElseThrow(() ->
                new IllegalStateException("No active trend config for test " + testCode
                        + " — configure it before tuning a baseline"));

        TrendPreprocessor preprocessor = new TrendPreprocessor(data.stratumReferences());
        List<Double> pool = new ArrayList<>();
        Map<String, Integer> exclusions = new LinkedHashMap<>();
        int rowsRead = 0;

        for (SampleResult sample : samples) {
            if (!testCode.equalsIgnoreCase(sample.testCode())) continue;
            rowsRead++;
            TrendPreprocessor.Normalization n = preprocessor.normalize(sample, config, GatingDecision.clear());
            if (n.included()) {
                pool.add(n.normalizedValue());
            } else {
                exclusions.merge(summarize(n.reason()), 1, Integer::sum);
            }
        }

        if (pool.size() < config.minWindowVolume()) {
            throw new IllegalStateException("Characterization pool holds only " + pool.size()
                    + " usable values for " + testCode + "; at least " + config.minWindowVolume()
                    + " are needed (the evaluator's own minimum window volume)");
        }

        double[] values = pool.stream().mapToDouble(Double::doubleValue).toArray();
        double center = ArlSimulator.mean(values);
        double sigma = ArlSimulator.standardDeviation(values);

        ArlSimulator.ArlEstimate estimate = simulator.tune(values, config.windowSize(), center, sigma,
                DEFAULT_TARGET_ARL0, detectBias, config.transform(), DEFAULT_ITERATIONS, 20260826L);

        Instant now = Instant.now();
        Baseline baseline = new Baseline(
                "BL-" + UUID.randomUUID().toString().substring(0, 8),
                testCode.toUpperCase(), instrumentId, reagentLot,
                center, sigma, estimate.controlLimitZ(), config.windowSize(),
                estimate.arl0(), estimate.arl1(), detectBias,
                "bootstrap-arl", now, now,
                sourceName + " (n=" + values.length + ")");

        var ledger = data.baselineLedger(testCode, instrumentId, reagentLot);
        ledger.append(baseline);

        int excluded = exclusions.values().stream().mapToInt(Integer::intValue).sum();
        return new TuningReport(baseline, rowsRead, values.length, excluded, exclusions,
                DEFAULT_TARGET_ARL0, ledger.path());
    }

    /** Collapses a per-sample exclusion reason to its category, so the report groups usefully. */
    private static String summarize(String reason) {
        if (reason == null || reason.isBlank()) return "unspecified";
        if (reason.startsWith("raw value")) return "outside truncation limits";
        if (reason.startsWith("no stratum reference")) return "no stratum reference configured";
        if (reason.startsWith("missing date of birth")) return "missing date of birth";
        return reason;
    }
}
