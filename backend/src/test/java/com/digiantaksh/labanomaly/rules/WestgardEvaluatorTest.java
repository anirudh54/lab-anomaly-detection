package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.QcPoint;
import com.digiantaksh.labanomaly.model.QcResult;
import com.digiantaksh.labanomaly.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WestgardEvaluatorTest {

    @TempDir
    Path tmp;

    private DataContext data;
    private WestgardEvaluator evaluator;
    private EvaluationSink sink;

    @BeforeEach
    void setUp() {
        data = TestFixtures.seededContext(tmp);
        evaluator = new WestgardEvaluator(data);
        sink = new EvaluationSink("BATCH-T");
    }

    /** Level 1 target is mean 80, SD 2.5, so value = 80 + z * 2.5. */
    private static QcResult level1(String id, double z) {
        return new QcResult(id, "GLUCOSE", 80 + z * 2.5, "LEVEL1", "INSTR1", "LOT4521",
                Instant.parse("2026-08-23T08:45:00Z"));
    }

    private static QcResult level2(String id, double z) {
        return new QcResult(id, "GLUCOSE", 240 + z * 7, "LEVEL2", "INSTR1", "LOT4521",
                Instant.parse("2026-08-23T08:47:00Z"));
    }

    private List<String> firedRules() {
        return sink.flags().stream().map(Flag::ruleCode).distinct().toList();
    }

    /** Pre-loads the level-1 history so multi-point rules have something to read. */
    private void seedHistory(double... zScores) {
        var ledger = data.qcHistoryLedger("GLUCOSE", "INSTR1", "LEVEL1");
        for (int i = 0; i < zScores.length; i++) {
            ledger.append(new QcPoint("SEED-" + i, "BATCH-PRIOR", "QCP" + i, "GLUCOSE", "INSTR1",
                    "LEVEL1", "LOT4521", 80 + zScores[i] * 2.5, zScores[i],
                    Instant.parse("2026-08-22T08:00:00Z"), Instant.now()));
        }
    }

    @Test
    @DisplayName("a point inside 2s fires nothing")
    void inControlFiresNothing() {
        evaluator.evaluate(List.of(level1("QC1", 0.4)), sink);
        assertTrue(sink.flags().isEmpty());
    }

    @Test
    @DisplayName("1-3s rejects, and 1-2s warns alongside it")
    void oneThreeSRejects() {
        evaluator.evaluate(List.of(level1("QC1", -3.6)), sink);

        assertTrue(firedRules().contains(RuleCodes.QC_1_3S));
        assertTrue(firedRules().contains(RuleCodes.QC_1_2S));
        Flag reject = sink.flags().stream()
                .filter(f -> f.ruleCode().equals(RuleCodes.QC_1_3S)).findFirst().orElseThrow();
        assertTrue(reject.message().contains("run rejected"));
    }

    @Test
    @DisplayName("1-2s alone warns without rejecting the run")
    void oneTwoSWarnsOnly() {
        evaluator.evaluate(List.of(level1("QC1", 2.4)), sink);

        assertEquals(List.of(RuleCodes.QC_1_2S), firedRules());
    }

    @Test
    @DisplayName("2-2s fires on two consecutive points beyond 2s on the same side")
    void twoTwoSFires() {
        seedHistory(2.3);
        evaluator.evaluate(List.of(level1("QC1", 2.5)), sink);

        assertTrue(firedRules().contains(RuleCodes.QC_2_2S));
    }

    @Test
    @DisplayName("2-2s does not fire when the two points straddle the mean")
    void twoTwoSNeedsSameSide() {
        seedHistory(-2.3);
        evaluator.evaluate(List.of(level1("QC1", 2.5)), sink);

        assertFalse(firedRules().contains(RuleCodes.QC_2_2S));
    }

    @Test
    @DisplayName("4-1s fires on four consecutive points beyond 1s on the same side")
    void fourOneSFires() {
        seedHistory(1.2, 1.4, 1.1);
        evaluator.evaluate(List.of(level1("QC1", 1.3)), sink);

        assertTrue(firedRules().contains(RuleCodes.QC_4_1S));
        assertFalse(firedRules().contains(RuleCodes.QC_1_2S), "none of these points exceeds 2s");
    }

    @Test
    @DisplayName("10x fires on ten consecutive points on one side of the mean, however small")
    void tenXFires() {
        seedHistory(0.2, 0.1, 0.3, 0.2, 0.4, 0.1, 0.2, 0.3, 0.1);
        evaluator.evaluate(List.of(level1("QC1", 0.2)), sink);

        assertTrue(firedRules().contains(RuleCodes.QC_10X));
    }

    @Test
    @DisplayName("10x does not fire when one of the ten crosses the mean")
    void tenXNeedsAllSameSide() {
        seedHistory(0.2, 0.1, -0.3, 0.2, 0.4, 0.1, 0.2, 0.3, 0.1);
        evaluator.evaluate(List.of(level1("QC1", 0.2)), sink);

        assertFalse(firedRules().contains(RuleCodes.QC_10X));
    }

    @Test
    @DisplayName("R-4s fires when two levels span more than 4s within one run")
    void rFourSFiresAcrossLevels() {
        evaluator.evaluate(List.of(level1("QC1", 2.3), level2("QC2", -2.1)), sink);

        assertTrue(firedRules().contains(RuleCodes.QC_R_4S));
    }

    @Test
    @DisplayName("R-4s does not fire on a spread under 4s")
    void rFourSQuietWithinSpan() {
        evaluator.evaluate(List.of(level1("QC1", 1.0), level2("QC2", -1.0)), sink);

        assertFalse(firedRules().contains(RuleCodes.QC_R_4S));
    }

    @Test
    @DisplayName("a QC point with no configured target is skipped with a reason, not silently dropped")
    void missingTargetIsSkipped() {
        QcResult orphan = new QcResult("QCX", "GLUCOSE", 100, "LEVEL3", "INSTR1", "LOT4521", Instant.now());
        evaluator.evaluate(List.of(orphan), sink);

        assertTrue(sink.flags().isEmpty());
        assertTrue(sink.executions().get(0).detail().contains("no active QC target"));
    }

    @Test
    @DisplayName("every accepted QC point is appended to its own trailing history ledger")
    void persistsToHistory() {
        evaluator.evaluate(List.of(level1("QC1", 0.4), level2("QC2", 0.1)), sink);

        assertEquals(1, data.qcHistoryLedger("GLUCOSE", "INSTR1", "LEVEL1").readAll().size());
        assertEquals(1, data.qcHistoryLedger("GLUCOSE", "INSTR1", "LEVEL2").readAll().size());
    }

    @Test
    @DisplayName("multi-point rules skip with a count when history is too short")
    void skipsWhenHistoryTooShort() {
        evaluator.evaluate(List.of(level1("QC1", 0.4)), sink);

        assertTrue(sink.executions().stream()
                .filter(e -> e.ruleCode().equals(RuleCodes.QC_10X))
                .allMatch(e -> e.detail().contains("insufficient QC history: 1 of 10")));
    }
}
