package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.QcPoint;
import com.digiantaksh.labanomaly.model.QcResult;
import com.digiantaksh.labanomaly.model.QcTarget;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Tier;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tier 2, part one: Westgard multirule QC evaluation.
 *
 * <p>Each incoming QC value is converted to a z-score against its assigned {@link QcTarget},
 * appended to the trailing history for its test + instrument + level, and then evaluated against
 * the classic multirule set. The multi-point rules (2-2s, 4-1s, 10x) read the trailing ledger, so
 * a run of drift is caught even when it spans several batches.
 *
 * <p>Rules implemented:
 * <ul>
 *   <li><b>1-2s</b> — one point beyond 2s. A warning, not a rejection: on its own it is the
 *       expected false-alarm rate, and it exists to trigger inspection of the rules below.</li>
 *   <li><b>1-3s</b> — one point beyond 3s. Random error, reject.</li>
 *   <li><b>2-2s</b> — two consecutive points beyond 2s on the same side. Systematic error.</li>
 *   <li><b>R-4s</b> — within one run, two levels spanning more than 4s. Random error.</li>
 *   <li><b>4-1s</b> — four consecutive points beyond 1s on the same side. Systematic error.</li>
 *   <li><b>10x</b> — ten consecutive points on the same side of the mean. Systematic error.</li>
 * </ul>
 */
public final class WestgardEvaluator {

    /** Trailing points to load per level — enough to satisfy 10x with room to spare. */
    private static final int HISTORY_DEPTH = 40;

    private final DataContext data;

    public WestgardEvaluator(DataContext data) {
        this.data = data;
    }

    /** Evaluates every QC point in the batch and persists each to its trailing history. */
    public void evaluate(List<QcResult> qcResults, EvaluationSink sink) {
        // Points accepted in this run, grouped by test+instrument, for the cross-level R-4s rule.
        Map<String, List<QcPoint>> runPoints = new LinkedHashMap<>();

        for (QcResult qc : qcResults) {
            Optional<QcTarget> target = data.qcTargets()
                    .findFor(qc.testCode(), qc.instrumentId(), qc.level(), qc.reagentLot());

            if (target.isEmpty()) {
                sink.skip(qc.qcId(), qc.testCode(), RuleCodes.QC_NO_TARGET,
                        "no active QC target for test=" + qc.testCode() + " instrument=" + qc.instrumentId()
                                + " level=" + qc.level() + " — Westgard rules cannot be evaluated");
                continue;
            }

            QcTarget t = target.get();
            if (!(t.targetSd() > 0)) {
                sink.skip(qc.qcId(), qc.testCode(), RuleCodes.QC_NO_TARGET,
                        "QC target for level " + qc.level() + " has a non-positive SD — cannot compute z-score");
                continue;
            }

            double z = (qc.value() - t.targetMean()) / t.targetSd();
            QcPoint point = new QcPoint(
                    "QCP-" + UUID.randomUUID().toString().substring(0, 8),
                    sink.batchId(), qc.qcId(), qc.testCode(), qc.instrumentId(), qc.level(),
                    qc.reagentLot(), qc.value(), z,
                    qc.timestamp() == null ? Instant.now() : qc.timestamp(), Instant.now());

            var ledger = data.qcHistoryLedger(qc.testCode(), qc.instrumentId(), qc.level());
            ledger.append(point);

            List<QcPoint> history = ledger.readLastN(HISTORY_DEPTH);
            applyPerLevelRules(qc, z, history, sink);

            runPoints.computeIfAbsent(qc.testCode() + "|" + qc.instrumentId(), k -> new ArrayList<>()).add(point);
        }

        runPoints.forEach((key, points) -> applyR4s(key, points, sink));
    }

    private void applyPerLevelRules(QcResult qc, double z, List<QcPoint> history, EvaluationSink sink) {
        String id = qc.qcId();
        String test = qc.testCode();
        String at = " (level " + qc.level() + ", " + qc.instrumentId() + ")";

        // 1-3s — rejection.
        if (Math.abs(z) > 3.0) {
            sink.fail(id, test, Tier.TIER2, RuleCodes.QC_1_3S, Severity.CRITICAL,
                    String.format("1-3s: QC value %.4g is %.2fs from target%s — run rejected",
                            qc.value(), z, at),
                    qc.value(), null, null, qc.instrumentId());
        } else {
            sink.pass(id, test, RuleCodes.QC_1_3S, String.format("z=%.2f within 3s%s", z, at));
        }

        // 1-2s — warning only.
        if (Math.abs(z) > 2.0) {
            sink.fail(id, test, Tier.TIER2, RuleCodes.QC_1_2S, Severity.WARNING,
                    String.format("1-2s warning: QC value %.4g is %.2fs from target%s", qc.value(), z, at),
                    qc.value(), null, null, qc.instrumentId());
        } else {
            sink.pass(id, test, RuleCodes.QC_1_2S, String.format("z=%.2f within 2s%s", z, at));
        }

        consecutiveRule(qc, history, sink, RuleCodes.QC_2_2S, 2, 2.0, true,
                "2-2s: two consecutive QC points beyond 2s on the same side" + at);
        consecutiveRule(qc, history, sink, RuleCodes.QC_4_1S, 4, 1.0, true,
                "4-1s: four consecutive QC points beyond 1s on the same side" + at);
        consecutiveRule(qc, history, sink, RuleCodes.QC_10X, 10, 0.0, false,
                "10x: ten consecutive QC points on the same side of the mean" + at);
    }

    /**
     * The shared shape of 2-2s, 4-1s and 10x: the last {@code n} points all on one side of the
     * mean, and (where {@code strict}) all beyond {@code threshold} standard deviations.
     */
    private void consecutiveRule(QcResult qc, List<QcPoint> history, EvaluationSink sink,
                                 String ruleCode, int n, double threshold, boolean strict, String message) {
        String id = qc.qcId();
        String test = qc.testCode();

        if (history.size() < n) {
            sink.skip(id, test, ruleCode,
                    "insufficient QC history: " + history.size() + " of " + n + " points required");
            return;
        }

        List<QcPoint> tail = history.subList(history.size() - n, history.size());
        boolean allPositive = tail.stream().allMatch(p -> p.zScore() > 0);
        boolean allNegative = tail.stream().allMatch(p -> p.zScore() < 0);
        boolean sameSide = allPositive || allNegative;
        boolean beyond = !strict || tail.stream().allMatch(p -> Math.abs(p.zScore()) > threshold);

        if (sameSide && beyond) {
            String side = allPositive ? "above" : "below";
            sink.fail(id, test, Tier.TIER2, ruleCode, Severity.CRITICAL,
                    message + " — all " + side + " target", qc.value(), null, null, qc.instrumentId());
        } else {
            sink.pass(id, test, ruleCode, "no " + ruleCode + " violation over the last " + n + " points");
        }
    }

    /**
     * R-4s: within one run, two QC levels for the same test and instrument spanning more than 4s.
     * Evaluated across the batch rather than from history, because it is explicitly a within-run
     * rule — a 4s spread accumulated over days is drift, not the random error R-4s detects.
     */
    private void applyR4s(String key, List<QcPoint> points, EvaluationSink sink) {
        String[] parts = key.split("\\|", 2);
        String test = parts[0];
        String instrument = parts.length > 1 ? parts[1] : "";

        if (points.size() < 2) {
            String subject = points.isEmpty() ? instrument : points.get(0).qcId();
            sink.skip(subject, test, RuleCodes.QC_R_4S,
                    "R-4s needs at least two QC levels in the run; found " + points.size());
            return;
        }

        QcPoint highest = points.stream().max(java.util.Comparator.comparingDouble(QcPoint::zScore)).orElseThrow();
        QcPoint lowest = points.stream().min(java.util.Comparator.comparingDouble(QcPoint::zScore)).orElseThrow();
        double span = highest.zScore() - lowest.zScore();

        if (span > 4.0) {
            sink.fail(highest.qcId(), test, Tier.TIER2, RuleCodes.QC_R_4S, Severity.CRITICAL,
                    String.format("R-4s: levels %s (%.2fs) and %s (%.2fs) span %.2fs within one run on %s",
                            highest.level(), highest.zScore(), lowest.level(), lowest.zScore(), span, instrument),
                    highest.value(), null, null, instrument);
        } else {
            sink.pass(highest.qcId(), test, RuleCodes.QC_R_4S,
                    String.format("within-run level span %.2fs is within 4s on %s", span, instrument));
        }
    }
}
