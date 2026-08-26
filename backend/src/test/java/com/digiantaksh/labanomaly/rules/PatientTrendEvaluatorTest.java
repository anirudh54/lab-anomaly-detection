package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.Baseline;
import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.Outcome;
import com.digiantaksh.labanomaly.model.TrendPoint;
import com.digiantaksh.labanomaly.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatientTrendEvaluatorTest {

    @TempDir
    Path tmp;

    private DataContext data;
    private PatientTrendEvaluator evaluator;
    private EvaluationSink sink;

    @BeforeEach
    void setUp() {
        data = TestFixtures.seededContext(tmp);
        evaluator = new PatientTrendEvaluator(data);
        sink = new EvaluationSink("BATCH-T");
    }

    /** Fills the glucose pool with {@code count} points centred on {@code mean}. */
    private void poolGlucose(int count, double mean) {
        var ledger = data.trendLedger("GLUCOSE");
        for (int i = 0; i < count; i++) {
            // Alternate either side so the pool mean is exactly `mean`.
            double offset = (i % 2 == 0 ? 1 : -1) * 0.02;
            ledger.append(new TrendPoint("TRP-" + i, "BATCH-PRIOR", "S" + i, "GLUCOSE", "INSTR1",
                    "LOT4521", 95, mean + offset, "GLUCOSE|MALE|18-65",
                    Instant.parse("2026-08-23T09:00:00Z"), Instant.now()));
        }
    }

    private void baseline(double center, double sigma, double z) {
        data.baselineLedger("GLUCOSE", "INSTR1", "LOT4521").append(new Baseline(
                "BL-T", "GLUCOSE", "INSTR1", "LOT4521", center, sigma, z, 60,
                500, 12, 0.08, "bootstrap-arl",
                Instant.now().minus(1, ChronoUnit.DAYS), Instant.now(), "test fixture"));
    }

    @Test
    @DisplayName("below the minimum window volume the evaluator abstains rather than guessing")
    void abstainsBelowMinimumVolume() {
        poolGlucose(10, 1.0);
        baseline(1.0, 0.16, 3.0);

        evaluator.evaluate("GLUCOSE", "INSTR1", "LOT4521", sink);

        assertTrue(sink.flags().isEmpty());
        var audit = sink.executions().get(0);
        assertEquals(Outcome.SKIP, audit.outcome());
        assertTrue(audit.detail().contains("insufficient volume: 10 of 60"));
    }

    @Test
    @DisplayName("with volume but no baseline the evaluator abstains and says which key is missing")
    void abstainsWithoutBaseline() {
        poolGlucose(60, 1.0);

        evaluator.evaluate("GLUCOSE", "INSTR1", "LOT4521", sink);

        var audit = sink.executions().get(0);
        assertEquals(Outcome.SKIP, audit.outcome());
        assertTrue(audit.detail().contains("no baseline in force"));
        assertTrue(audit.detail().contains("run BaselineTuner"));
    }

    @Test
    @DisplayName("a pool sitting on the baseline centre passes")
    void inControlPoolPasses() {
        poolGlucose(60, 1.0);
        baseline(1.0, 0.16, 3.0);

        evaluator.evaluate("GLUCOSE", "INSTR1", "LOT4521", sink);

        assertTrue(sink.flags().isEmpty());
        assertEquals(Outcome.PASS, sink.executions().get(0).outcome());
    }

    @Test
    @DisplayName("a shifted pool beyond the control limit is flagged, with the bias expressed as a percentage")
    void shiftedPoolIsFlagged() {
        // sigma 0.16 over n=60 gives SE ~0.0207; a 3s limit is ~0.062. Shift by 0.10.
        poolGlucose(60, 1.10);
        baseline(1.0, 0.16, 3.0);

        evaluator.evaluate("GLUCOSE", "INSTR1", "LOT4521", sink);

        assertEquals(1, sink.flags().size());
        Flag flag = sink.flags().get(0);
        assertEquals(RuleCodes.TREND_SHIFT, flag.ruleCode());
        assertTrue(flag.message().contains("shifted high"));
        assertTrue(flag.message().contains("+10.0% bias"), flag.message());
        assertEquals("GLUCOSE@INSTR1", flag.subjectId());
    }

    @Test
    @DisplayName("a shift just inside the control limit stays quiet")
    void smallShiftStaysQuiet() {
        poolGlucose(60, 1.01);
        baseline(1.0, 0.16, 3.0);

        evaluator.evaluate("GLUCOSE", "INSTR1", "LOT4521", sink);

        assertTrue(sink.flags().isEmpty());
    }

    @Test
    @DisplayName("only the last window_size points participate, so old data ages out")
    void onlyTheTrailingWindowParticipates() {
        poolGlucose(60, 1.30);   // old, badly shifted
        poolGlucose(60, 1.00);   // recent, in control
        baseline(1.0, 0.16, 3.0);

        evaluator.evaluate("GLUCOSE", "INSTR1", "LOT4521", sink);

        assertTrue(sink.flags().isEmpty(), "the 60 stale points must not drag the verdict");
    }

    @Test
    @DisplayName("a later baseline supersedes an earlier one without the earlier being edited")
    void latestBaselineWins() {
        poolGlucose(60, 1.10);
        baseline(1.0, 0.16, 3.0);
        // A newer baseline recentred on the shifted pool: the shift is now the expected state.
        data.baselineLedger("GLUCOSE", "INSTR1", "LOT4521").append(new Baseline(
                "BL-NEW", "GLUCOSE", "INSTR1", "LOT4521", 1.10, 0.16, 3.0, 60,
                500, 12, 0.08, "bootstrap-arl", Instant.now(), Instant.now(), "recentred"));

        evaluator.evaluate("GLUCOSE", "INSTR1", "LOT4521", sink);

        assertTrue(sink.flags().isEmpty());
        assertEquals(2, data.baselineLedger("GLUCOSE", "INSTR1", "LOT4521").readAll().size(),
                "the superseded baseline stays in the ledger for audit");
    }

    @Test
    @DisplayName("a test with no trend config abstains rather than inventing a window")
    void abstainsWithoutTrendConfig() {
        evaluator.evaluate("SODIUM", "INSTR1", "LOT1", sink);

        assertEquals(Outcome.SKIP, sink.executions().get(0).outcome());
        assertTrue(sink.executions().get(0).detail().contains("no active trend config"));
    }
}
