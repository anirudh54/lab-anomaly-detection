package com.digiantaksh.labanomaly.pipeline;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.io.BatchData;
import com.digiantaksh.labanomaly.io.BatchFileReader;
import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.Outcome;
import com.digiantaksh.labanomaly.model.RuleExecution;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Tier;
import com.digiantaksh.labanomaly.rules.RuleCodes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end over the shipped demo batch, against the shipped reference config.
 *
 * <p>This test exists to keep the fixtures honest: the readme promises that
 * {@code BATCH-DEMO-001.csv} contains one of each failure mode, and every assertion below is one
 * of those promises. If someone edits the demo batch or the seeded config and the documented
 * behaviour changes, this fails rather than the readme quietly becoming wrong.
 *
 * <p>The shipped config and input are copied into a temp root, so the run never touches the
 * repository's own ledgers.
 */
class DemoBatchTest {

    @TempDir
    Path tmp;

    private DataContext data;
    private BatchResult result;

    @BeforeEach
    void processDemoBatch() throws IOException {
        Path repoData = Path.of("data");
        Files.createDirectories(tmp.resolve("reference"));
        try (Stream<Path> refs = Files.list(repoData.resolve("reference"))) {
            for (Path ref : refs.toList()) {
                Files.copy(ref, tmp.resolve("reference").resolve(ref.getFileName()),
                        StandardCopyOption.REPLACE_EXISTING);
            }
        }

        data = new DataContext(tmp);
        data.initialize();

        BatchData batch = new BatchFileReader()
                .read(repoData.resolve("input").resolve("BATCH-DEMO-001.csv"), "BATCH-DEMO-001");
        result = new BatchProcessor(data).process(batch);
    }

    private Optional<Flag> flagFor(String subjectId, String ruleCode) {
        return result.flags().stream()
                .filter(f -> f.subjectId().equals(subjectId) && f.ruleCode().equals(ruleCode))
                .findFirst();
    }

    private List<RuleExecution> auditFor(String subjectId, String ruleCode) {
        return result.executions().stream()
                .filter(e -> e.subjectId().equals(subjectId) && e.ruleCode().equals(ruleCode))
                .toList();
    }

    @Test
    @DisplayName("the demo batch holds 10 samples and 2 QC points across two tests")
    void batchShape() {
        assertEquals(10, result.sampleCount());
        assertEquals(2, result.qcCount());
    }

    @Test
    @DisplayName("G003 raises a repeat-range violation naming its stratum")
    void g003RepeatRangeViolation() {
        Flag flag = flagFor("G003", RuleCodes.REPEAT_RANGE).orElseThrow();

        assertEquals(Tier.TIER1, flag.tier());
        assertEquals(Severity.CRITICAL, flag.severity());
        assertEquals(380.0, flag.observedValue());
        assertEquals(350.0, flag.expectedHigh());
        assertTrue(flag.message().contains("stratum[MALE 18-65]"));
    }

    @Test
    @DisplayName("G004 raises a dilution-range violation")
    void g004DilutionRangeViolation() {
        Flag flag = flagFor("G004", RuleCodes.DILUTION_RANGE).orElseThrow();

        assertEquals(750.0, flag.observedValue());
        assertEquals(700.0, flag.expectedHigh());
    }

    @Test
    @DisplayName("G005 is hard-excluded by its clot flag and never range-checked")
    void g005ClotHardExcluded() {
        Flag flag = flagFor("G005", RuleCodes.INSTRUMENT_FLAG).orElseThrow();
        assertEquals(Severity.CRITICAL, flag.severity());
        assertTrue(flag.message().contains("Clotted specimen"));

        assertTrue(auditFor("G005", RuleCodes.REPEAT_RANGE).stream()
                .allMatch(e -> e.outcome() == Outcome.SKIP));
        assertTrue(flagFor("G005", RuleCodes.REPEAT_RANGE).isEmpty());
    }

    @Test
    @DisplayName("G006 has no DOB: the stratified check is skipped and flagged, and it leaves the trend pool")
    void g006MissingDob() {
        Flag flag = flagFor("G006", RuleCodes.MISSING_DOB).orElseThrow();
        assertEquals(Severity.WARNING, flag.severity());
        assertTrue(flag.message().contains("no fallback to an unstratified range"));

        assertTrue(auditFor("G006", RuleCodes.TREND_NORMALIZE).stream()
                .allMatch(e -> e.outcome() == Outcome.SKIP
                        && e.detail().contains("missing date of birth")));
    }

    @Test
    @DisplayName("G008 keeps its Tier 1 checks but is excluded from trend only")
    void g008SoftFlagExcludesTrendOnly() {
        Flag flag = flagFor("G008", RuleCodes.INSTRUMENT_FLAG).orElseThrow();
        assertEquals(Severity.WARNING, flag.severity());
        assertTrue(flag.message().contains("Excluded from trend only"));

        assertTrue(auditFor("G008", RuleCodes.TREND_NORMALIZE).stream()
                .allMatch(e -> e.outcome() == Outcome.SKIP));
        assertFalse(auditFor("G008", RuleCodes.REPEAT_RANGE).isEmpty(),
                "a soft-flagged sample must still be seen by Tier 1");
    }

    @Test
    @DisplayName("QC001 trips Westgard 1-3s and rejects the run")
    void qc001TripsOneThreeS() {
        Flag flag = flagFor("QC001", RuleCodes.QC_1_3S).orElseThrow();

        assertEquals(Tier.TIER2, flag.tier());
        assertEquals(Severity.CRITICAL, flag.severity());
        assertTrue(flag.message().contains("run rejected"));
    }

    @Test
    @DisplayName("both trend evaluators abstain on this batch for want of volume")
    void bothTrendsAbstainForVolume() {
        RuleExecution glucose = auditFor("GLUCOSE@INSTR1", RuleCodes.TREND_SHIFT).get(0);
        RuleExecution ferritin = auditFor("FERRITIN@INSTR2", RuleCodes.TREND_SHIFT).get(0);

        assertEquals(Outcome.SKIP, glucose.outcome());
        assertTrue(glucose.detail().contains("of 60 eligible patient results"));
        assertEquals(Outcome.SKIP, ferritin.outcome());
        assertTrue(ferritin.detail().contains("of 80 eligible patient results"));
    }

    @Test
    @DisplayName("only the eligible samples reach the trend pool")
    void onlyEligibleSamplesArePooled() {
        assertEquals(6, result.trendPointsAdded(),
                "G004 truncated, G005 hard-excluded, G006 no DOB, G008 soft-excluded");
        assertEquals(4, data.trendLedger("GLUCOSE").readAll().size());
        assertEquals(2, data.trendLedger("FERRITIN").readAll().size());
    }

    @Test
    @DisplayName("every check that ran is in the audit trail, including the skips and why")
    void auditTrailIsComplete() {
        assertFalse(result.executions().isEmpty());
        assertEquals(result.executions().size(), data.audit().readAll().size());
        assertTrue(result.executions().stream()
                .filter(e -> e.outcome() == Outcome.SKIP)
                .allMatch(e -> !e.detail().isBlank()),
                "a skip with no reason is useless to a reviewer");
    }

    @Test
    @DisplayName("flags are persisted to the immutable flags ledger")
    void flagsArePersisted() {
        assertEquals(result.flags().size(), data.flags().readAll().size());
        assertTrue(data.flags().readAll().stream().allMatch(f -> f.batchId().equals("BATCH-DEMO-001")));
    }

    @Test
    @DisplayName("a reviewer-facing xlsx report is written for the batch")
    void reportIsWritten() {
        assertTrue(Files.exists(result.reportPath()));
        assertEquals("BATCH-DEMO-001_flags.xlsx", result.reportPath().getFileName().toString());
    }

    @Test
    @DisplayName("processing the same batch twice pools its results twice — ledgers are append-only, not idempotent")
    void reprocessingAppends() {
        BatchData batch = new BatchFileReader()
                .read(Path.of("data").resolve("input").resolve("BATCH-DEMO-001.csv"), "BATCH-DEMO-001");
        new BatchProcessor(data).process(batch);

        assertEquals(8, data.trendLedger("GLUCOSE").readAll().size(), "4 pooled per run");
        assertEquals(4, data.trendLedger("FERRITIN").readAll().size(), "2 pooled per run");
        assertEquals(result.flags().size() * 2 + 1, data.flags().readAll().size(),
                "the second run additionally trips 2-2s, now that level 1 has two low QC points");
    }
}
