package com.digiantaksh.labanomaly.pipeline;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.io.BatchData;
import com.digiantaksh.labanomaly.io.ReportGenerator;
import com.digiantaksh.labanomaly.model.QcResult;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.TrendConfig;
import com.digiantaksh.labanomaly.model.TrendPoint;
import com.digiantaksh.labanomaly.rules.EvaluationSink;
import com.digiantaksh.labanomaly.rules.GatingDecision;
import com.digiantaksh.labanomaly.rules.InstrumentFlagEvaluator;
import com.digiantaksh.labanomaly.rules.PatientTrendEvaluator;
import com.digiantaksh.labanomaly.rules.RuleCodes;
import com.digiantaksh.labanomaly.rules.SampleRuleEngine;
import com.digiantaksh.labanomaly.rules.TrendPreprocessor;
import com.digiantaksh.labanomaly.rules.WestgardEvaluator;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The sequential orchestrator: one batch in, flags and an audit trail out.
 *
 * <p>Order matters and is deliberate:
 * <ol>
 *   <li><b>Gate</b> on instrument/result flags, so an unusable sample never produces a misleading
 *       range violation.</li>
 *   <li><b>Tier 1</b> per-sample range checks on what survived the gate.</li>
 *   <li><b>Normalize</b> eligible results into the trend pool, and persist them — the pool must
 *       include this batch before the trend is evaluated, or the newest data would never
 *       participate in its own verdict.</li>
 *   <li><b>Westgard</b> over the batch's QC points.</li>
 *   <li><b>Trend</b> per test over the now-current pool.</li>
 * </ol>
 *
 * <p>Ledger writes happen once, at the end, so a batch that throws part-way through leaves no
 * half-written flag set behind. The trend pool is the exception: it is written before the trend
 * evaluation that reads it, by necessity.
 */
public final class BatchProcessor {

    private final DataContext data;
    private final InstrumentFlagEvaluator instrumentFlags;
    private final SampleRuleEngine sampleRules;
    private final TrendPreprocessor trendPreprocessor;
    private final WestgardEvaluator westgard;
    private final PatientTrendEvaluator patientTrend;
    private final ReportGenerator reports = new ReportGenerator();

    public BatchProcessor(DataContext data) {
        this.data = data;
        this.instrumentFlags = new InstrumentFlagEvaluator(data.instrumentFlagPolicies());
        this.sampleRules = new SampleRuleEngine(data.referenceRanges());
        this.trendPreprocessor = new TrendPreprocessor(data.stratumReferences());
        this.westgard = new WestgardEvaluator(data);
        this.patientTrend = new PatientTrendEvaluator(data);
    }

    public BatchResult process(BatchData batch) {
        data.initialize();
        EvaluationSink sink = new EvaluationSink(batch.batchId());

        // 1-3: gate, Tier 1, and normalization, one pass over the samples.
        Map<String, List<TrendPoint>> newPoints = new LinkedHashMap<>();
        for (SampleResult sample : batch.samples()) {
            GatingDecision gating = instrumentFlags.evaluate(sample, sink);
            sampleRules.evaluate(sample, gating, sink);
            normalize(sample, gating, sink, newPoints);
        }

        int trendPointsAdded = 0;
        for (Map.Entry<String, List<TrendPoint>> entry : newPoints.entrySet()) {
            data.trendLedger(entry.getKey()).appendAll(entry.getValue());
            trendPointsAdded += entry.getValue().size();
        }

        // 4: Westgard multirule QC. This persists its own points as it goes.
        westgard.evaluate(batch.qcResults(), sink);

        // 5: patient-based trend, per test, against the pool this batch has just contributed to.
        for (String testCode : batch.testCodes()) {
            String instrument = dominantInstrument(batch, testCode);
            String lot = dominantLot(batch, testCode);
            patientTrend.evaluate(testCode, instrument, lot, sink);
        }

        data.flags().appendAll(sink.flags());
        data.audit().appendAll(sink.executions());

        Path report = reports.write(data.reportsDir(), batch.batchId(), sink.flags(), sink.executions());

        return new BatchResult(batch.batchId(), batch.sourceName(), batch.samples().size(),
                batch.qcResults().size(), trendPointsAdded, sink.flags(), sink.executions(), report);
    }

    private void normalize(SampleResult sample, GatingDecision gating, EvaluationSink sink,
                           Map<String, List<TrendPoint>> newPoints) {
        Optional<TrendConfig> configOpt = data.trendConfigs().findFor(sample.testCode());
        if (configOpt.isEmpty()) {
            sink.skip(sample.sampleId(), sample.testCode(), RuleCodes.TREND_NORMALIZE,
                    "no active trend config for test " + sample.testCode() + " — not pooled");
            return;
        }

        TrendPreprocessor.Normalization normalization =
                trendPreprocessor.normalize(sample, configOpt.get(), gating);

        if (!normalization.included()) {
            sink.skip(sample.sampleId(), sample.testCode(), RuleCodes.TREND_NORMALIZE, normalization.reason());
            return;
        }

        sink.pass(sample.sampleId(), sample.testCode(), RuleCodes.TREND_NORMALIZE, normalization.reason());
        newPoints.computeIfAbsent(sample.testCode(), k -> new ArrayList<>())
                .add(trendPreprocessor.toPoint(sample, normalization, sink.batchId()));
    }

    /**
     * The instrument this batch attributed the test to, used to select the baseline in force.
     * Batches are expected to be single-instrument per test; where they are not, the most common
     * instrument wins and the audit trail still records which samples came from where.
     */
    private String dominantInstrument(BatchData batch, String testCode) {
        return dominant(batch.samples().stream()
                .filter(s -> testCode.equalsIgnoreCase(s.testCode()))
                .map(SampleResult::instrumentId).toList())
                .or(() -> dominant(batch.qcResults().stream()
                        .filter(q -> testCode.equalsIgnoreCase(q.testCode()))
                        .map(QcResult::instrumentId).toList()))
                .orElse("");
    }

    private String dominantLot(BatchData batch, String testCode) {
        return dominant(batch.samples().stream()
                .filter(s -> testCode.equalsIgnoreCase(s.testCode()))
                .map(SampleResult::reagentLot).toList())
                .or(() -> dominant(batch.qcResults().stream()
                        .filter(q -> testCode.equalsIgnoreCase(q.testCode()))
                        .map(QcResult::reagentLot).toList()))
                .orElse("");
    }

    private static Optional<String> dominant(List<String> values) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String v : values) {
            if (v != null && !v.isBlank()) counts.merge(v, 1L, Long::sum);
        }
        return counts.entrySet().stream().max(Comparator.comparingLong(Map.Entry::getValue)).map(Map.Entry::getKey);
    }
}
