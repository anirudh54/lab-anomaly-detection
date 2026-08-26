package com.digiantaksh.labanomaly.tuning;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.io.BatchFileReader;
import com.digiantaksh.labanomaly.model.Baseline;
import com.digiantaksh.labanomaly.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BaselineTuningServiceTest {

    @TempDir
    Path tmp;

    private DataContext data;
    private BaselineTuningService service;

    @BeforeEach
    void setUp() {
        data = TestFixtures.seededContext(tmp);
        service = new BaselineTuningService(data);
    }

    private Path generateGlucose(int count, long seed) {
        Path out = tmp.resolve("characterization").resolve("GLUCOSE_ref.csv");
        new SyntheticCharacterizationGenerator().generate(data, "GLUCOSE", out, count, seed);
        return out;
    }

    @Test
    @DisplayName("the generator writes a file the ordinary batch reader can consume")
    void generatorOutputIsReadable() {
        Path file = generateGlucose(200, 3);

        var batch = new BatchFileReader().read(file, "CHR");

        assertEquals(200, batch.samples().size());
        assertTrue(batch.samples().stream().allMatch(s -> s.testCode().equals("GLUCOSE")));
    }

    @Test
    @DisplayName("tuning appends a baseline carrying a validated limit and both ARL estimates")
    void tuningProducesABaseline() {
        Path file = generateGlucose(2_000, 7);

        var report = service.tuneFromFile(file, "GLUCOSE", "INSTR1", "LOT4521", 0.08);
        Baseline baseline = report.baseline();

        assertEquals("GLUCOSE", baseline.testCode());
        assertEquals("bootstrap-arl", baseline.method());
        assertEquals(60, baseline.windowSize(), "window size comes from the trend config, not a guess");
        assertEquals(0.08, baseline.detectBias());
        assertTrue(baseline.controlLimitZ() > 1.0);
        assertTrue(baseline.sigma() > 0);
        assertTrue(baseline.arl0() >= BaselineTuningService.DEFAULT_TARGET_ARL0);
        assertTrue(baseline.arl1() > 1.0);
        assertTrue(baseline.source().contains("n="));
    }

    @Test
    @DisplayName("the pool is built with the same exclusions the runtime pipeline applies")
    void reportsExclusionsByCategory() {
        Path file = generateGlucose(2_000, 7);

        var report = service.tuneFromFile(file, "GLUCOSE", "INSTR1", "LOT4521", 0.08);

        assertEquals(2_000, report.rowsRead());
        assertEquals(report.rowsRead(), report.pooledValues() + report.excludedValues());
        assertTrue(report.excludedValues() > 0, "the generator seeds pathological and missing-DOB rows");
        assertTrue(report.exclusionReasons().containsKey("missing date of birth"));
    }

    @Test
    @DisplayName("a tuned baseline supersedes the placeholder without editing it")
    void supersedesPlaceholderByAppending() {
        var ledger = data.baselineLedger("GLUCOSE", "INSTR1", "LOT4521");
        ledger.append(new Baseline("BL-PLACEHOLDER", "GLUCOSE", "INSTR1", "LOT4521", 1.0, 0.16, 3.0, 60,
                0, 0, 0, "placeholder", Instant.EPOCH, Instant.EPOCH, "placeholder"));

        var report = service.tuneFromFile(generateGlucose(2_000, 7), "GLUCOSE", "INSTR1", "LOT4521", 0.08);

        List<Baseline> all = ledger.readAll();
        assertEquals(2, all.size(), "the placeholder must still be in the ledger");
        assertEquals("BL-PLACEHOLDER", all.get(0).baselineId());
        assertEquals(report.baseline().baselineId(),
                data.currentBaseline("GLUCOSE", "INSTR1", "LOT4521").orElseThrow().baselineId());
    }

    @Test
    @DisplayName("a pool thinner than the evaluator's own minimum is refused, not tuned anyway")
    void refusesThinPool() {
        Path file = generateGlucose(20, 7);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> service.tuneFromFile(file, "GLUCOSE", "INSTR1", "LOT4521", 0.08));
        assertTrue(e.getMessage().contains("usable values"));
    }

    @Test
    @DisplayName("tuning a test with no trend config names the missing config rather than failing obscurely")
    void refusesUnconfiguredTest() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> service.tune(List.of(), "SODIUM", "INSTR1", "LOT1", 0.08, "none"));
        assertTrue(e.getMessage().contains("No active trend config for test SODIUM"));
    }

    @Test
    @DisplayName("a LOG test tunes in log-ratio space, so its centre sits near zero")
    void logTestCentresNearZero() {
        Path out = tmp.resolve("characterization").resolve("FERRITIN_ref.csv");
        new SyntheticCharacterizationGenerator().generate(data, "FERRITIN", out, 2_000, 11);

        var report = service.tuneFromFile(out, "FERRITIN", "INSTR2", "LOTF900", 0.15);

        assertEquals(0.0, report.baseline().center(), 0.2,
                "a log-ratio pool centres on zero, unlike the LINEAR pools which centre on one");
    }
}
