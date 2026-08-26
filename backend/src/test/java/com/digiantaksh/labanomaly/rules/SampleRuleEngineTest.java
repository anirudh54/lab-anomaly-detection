package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.Flag;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SampleRuleEngineTest {

    @TempDir
    Path tmp;

    private SampleRuleEngine engine;
    private EvaluationSink sink;

    @BeforeEach
    void setUp() {
        DataContext data = TestFixtures.seededContext(tmp);
        engine = new SampleRuleEngine(data.referenceRanges());
        sink = new EvaluationSink("BATCH-T");
    }

    private List<String> ruleCodes() {
        return sink.executions().stream().map(RuleExecution::ruleCode).toList();
    }

    @Test
    @DisplayName("a repeat result above the repeat range is flagged as critical")
    void flagsRepeatRangeViolation() {
        engine.evaluate(TestFixtures.builder("G003", "GLUCOSE", 380, Sex.MALE).age(48).repeatCount(2).build(),
                GatingDecision.clear(), sink);

        assertEquals(1, sink.flags().size());
        Flag flag = sink.flags().get(0);
        assertEquals(RuleCodes.REPEAT_RANGE, flag.ruleCode());
        assertEquals(Severity.CRITICAL, flag.severity());
        assertEquals(380.0, flag.observedValue());
        assertEquals(350.0, flag.expectedHigh());
        assertTrue(flag.message().contains("stratum[MALE 18-65]"));
    }

    @Test
    @DisplayName("a diluted result above the dilution range is flagged")
    void flagsDilutionRangeViolation() {
        engine.evaluate(TestFixtures.builder("G004", "GLUCOSE", 750, Sex.MALE).age(57).dilutionFactor(10).build(),
                GatingDecision.clear(), sink);

        assertEquals(1, sink.flags().size());
        assertEquals(RuleCodes.DILUTION_RANGE, sink.flags().get(0).ruleCode());
        assertEquals(700.0, sink.flags().get(0).expectedHigh());
    }

    @Test
    @DisplayName("a repeat result inside the range passes and raises nothing")
    void passesRepeatInRange() {
        engine.evaluate(TestFixtures.builder("G010", "GLUCOSE", 120, Sex.MALE).age(40).repeatCount(2).build(),
                GatingDecision.clear(), sink);

        assertTrue(sink.flags().isEmpty());
        assertEquals(Outcome.PASS, sink.executions().get(0).outcome());
    }

    @Test
    @DisplayName("a result that is both repeated and diluted is checked against both ranges")
    void checksBothRangesWhenBothApply() {
        engine.evaluate(TestFixtures.builder("G011", "GLUCOSE", 120, Sex.MALE).age(40)
                .repeatCount(2).dilutionFactor(5).build(), GatingDecision.clear(), sink);

        assertEquals(List.of(RuleCodes.REPEAT_RANGE, RuleCodes.DILUTION_RANGE), ruleCodes());
    }

    @Test
    @DisplayName("a plain result is neither repeated nor diluted, so no Tier 1 range applies")
    void skipsWhenNoRangeApplies() {
        engine.evaluate(TestFixtures.builder("G001", "GLUCOSE", 95, Sex.MALE).age(41).build(),
                GatingDecision.clear(), sink);

        assertTrue(sink.flags().isEmpty());
        RuleExecution audit = sink.executions().get(0);
        assertEquals(Outcome.SKIP, audit.outcome());
        assertTrue(audit.detail().contains("neither a repeat"));
    }

    @Test
    @DisplayName("missing DOB skips the stratified check and flags it, with no unstratified fallback")
    void missingDobIsFlaggedNotDefaulted() {
        engine.evaluate(TestFixtures.builder("G006", "GLUCOSE", 99, Sex.MALE)
                .noDateOfBirth().repeatCount(2).build(), GatingDecision.clear(), sink);

        assertEquals(1, sink.flags().size());
        Flag flag = sink.flags().get(0);
        assertEquals(RuleCodes.MISSING_DOB, flag.ruleCode());
        assertEquals(Severity.WARNING, flag.severity());
        assertTrue(flag.message().contains("no fallback to an unstratified range"));
        assertTrue(ruleCodes().stream().noneMatch(c -> c.equals(RuleCodes.REPEAT_RANGE)),
                "the stratified range check must not run at all");
    }

    @Test
    @DisplayName("a hard-excluded sample is not range-checked and the audit says why")
    void hardExcludedSampleIsNotChecked() {
        engine.evaluate(TestFixtures.builder("G005", "GLUCOSE", 9999, Sex.FEMALE).repeatCount(2).build(),
                new GatingDecision(true, true, List.of("C")), sink);

        assertTrue(sink.flags().isEmpty(), "a clotted sample must not produce a range violation");
        RuleExecution audit = sink.executions().get(0);
        assertEquals(Outcome.SKIP, audit.outcome());
        assertTrue(audit.detail().contains("hard-excluded by instrument flag C"));
    }

    @Test
    @DisplayName("a test with no configured range records a skip naming the gap")
    void skipsWhenNoRangeConfigured() {
        engine.evaluate(TestFixtures.builder("X1", "SODIUM", 140, Sex.MALE).repeatCount(2).build(),
                GatingDecision.clear(), sink);

        RuleExecution audit = sink.executions().get(0);
        assertEquals(RuleCodes.NO_REFERENCE_RANGE, audit.ruleCode());
        assertTrue(audit.detail().contains("test=SODIUM"));
    }
}
