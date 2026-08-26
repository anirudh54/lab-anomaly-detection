package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.Outcome;
import com.digiantaksh.labanomaly.model.RuleExecution;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Sex;
import com.digiantaksh.labanomaly.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InstrumentFlagEvaluatorTest {

    @TempDir
    Path tmp;

    private InstrumentFlagEvaluator evaluator;
    private EvaluationSink sink;

    @BeforeEach
    void setUp() {
        DataContext data = TestFixtures.seededContext(tmp);
        evaluator = new InstrumentFlagEvaluator(data.instrumentFlagPolicies());
        sink = new EvaluationSink("BATCH-T");
    }

    @Test
    @DisplayName("a clean sample passes the gate and stays eligible for trend")
    void cleanSamplePasses() {
        GatingDecision decision = evaluator.evaluate(
                TestFixtures.sample("S1", "GLUCOSE", 95, Sex.MALE), sink);

        assertFalse(decision.hardExcluded());
        assertTrue(decision.eligibleForTrend());
        assertTrue(sink.flags().isEmpty());
    }

    @Test
    @DisplayName("a clot flag hard-excludes the sample and raises a critical flag")
    void clotHardExcludes() {
        GatingDecision decision = evaluator.evaluate(
                TestFixtures.builder("S2", "GLUCOSE", 110, Sex.FEMALE).flags("C").build(), sink);

        assertTrue(decision.hardExcluded());
        assertFalse(decision.eligibleForTrend());
        assertEquals(1, sink.flags().size());
        assertEquals(Severity.CRITICAL, sink.flags().get(0).severity());
        assertTrue(sink.flags().get(0).message().contains("Clotted specimen"));
    }

    @Test
    @DisplayName("a haemolysis flag leaves Tier 1 intact but takes the sample out of the trend pool")
    void haemolysisExcludesFromTrendOnly() {
        GatingDecision decision = evaluator.evaluate(
                TestFixtures.builder("S3", "GLUCOSE", 92, Sex.MALE).flags("H").build(), sink);

        assertFalse(decision.hardExcluded(), "Tier 1 must still run for a soft-flagged sample");
        assertTrue(decision.trendExcluded());
        assertEquals(Severity.WARNING, sink.flags().get(0).severity());
    }

    @Test
    @DisplayName("an informational flag changes nothing and raises no flag")
    void informationalFlagIsInert() {
        GatingDecision decision = evaluator.evaluate(
                TestFixtures.builder("S4", "GLUCOSE", 95, Sex.MALE).flags("R").build(), sink);

        assertTrue(decision.eligibleForTrend());
        assertTrue(sink.flags().isEmpty());
    }

    @Test
    @DisplayName("an unrecognised flag code is audited but does not discard a patient result")
    void unknownCodeDoesNotGate() {
        GatingDecision decision = evaluator.evaluate(
                TestFixtures.builder("S5", "GLUCOSE", 95, Sex.MALE).flags("ZZ").build(), sink);

        assertTrue(decision.eligibleForTrend());
        assertTrue(sink.flags().isEmpty());

        RuleExecution audit = sink.executions().get(0);
        assertEquals(Outcome.SKIP, audit.outcome());
        assertTrue(audit.detail().contains("unrecognised instrument flag 'ZZ'"));
    }

    @Test
    @DisplayName("the strictest action wins when several flags are present")
    void strictestActionWins() {
        GatingDecision decision = evaluator.evaluate(
                TestFixtures.builder("S6", "GLUCOSE", 95, Sex.MALE).flags("H", "C").build(), sink);

        assertTrue(decision.hardExcluded());
        assertEquals(2, sink.flags().size(), "each triggering flag is reported on its own terms");
    }
}
