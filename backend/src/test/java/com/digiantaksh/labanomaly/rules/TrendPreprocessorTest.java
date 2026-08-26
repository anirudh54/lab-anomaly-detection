package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.Sex;
import com.digiantaksh.labanomaly.model.TrendConfig;
import com.digiantaksh.labanomaly.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrendPreprocessorTest {

    @TempDir
    Path tmp;

    private DataContext data;
    private TrendPreprocessor preprocessor;
    private TrendConfig glucose;
    private TrendConfig ferritin;

    @BeforeEach
    void setUp() {
        data = TestFixtures.seededContext(tmp);
        preprocessor = new TrendPreprocessor(data.stratumReferences());
        glucose = data.trendConfigs().findFor("GLUCOSE").orElseThrow();
        ferritin = data.trendConfigs().findFor("FERRITIN").orElseThrow();
    }

    @Test
    @DisplayName("a LINEAR test normalizes to a plain ratio against its stratum median")
    void linearNormalizesToRatio() {
        var result = preprocessor.normalize(
                TestFixtures.builder("S1", "GLUCOSE", 95, Sex.MALE).age(40).build(),
                glucose, GatingDecision.clear());

        assertTrue(result.included());
        assertEquals(1.0, result.normalizedValue(), 1e-9, "95 against a median of 95");
        assertEquals("GLUCOSE|MALE|18-65", result.stratumKey());
    }

    @Test
    @DisplayName("the same raw value normalizes differently in different strata — the whole point")
    void normalizationRemovesCaseMix() {
        double male = preprocessor.normalize(
                TestFixtures.builder("S1", "GLUCOSE", 95, Sex.MALE).age(40).build(),
                glucose, GatingDecision.clear()).normalizedValue();
        double female = preprocessor.normalize(
                TestFixtures.builder("S2", "GLUCOSE", 95, Sex.FEMALE).age(40).build(),
                glucose, GatingDecision.clear()).normalizedValue();

        assertEquals(95.0 / 95.0, male, 1e-9);
        assertEquals(95.0 / 92.0, female, 1e-9);
    }

    @Test
    @DisplayName("a LOG test normalizes to the log of the ratio, so a proportional bias becomes additive")
    void logNormalizesToLogRatio() {
        var atMedian = preprocessor.normalize(
                TestFixtures.builder("F1", "FERRITIN", 120, Sex.MALE).age(50).build(),
                ferritin, GatingDecision.clear());
        var tenPercentHigh = preprocessor.normalize(
                TestFixtures.builder("F2", "FERRITIN", 132, Sex.MALE).age(50).build(),
                ferritin, GatingDecision.clear());

        assertEquals(0.0, atMedian.normalizedValue(), 1e-9);
        assertEquals(Math.log(1.1), tenPercentHigh.normalizedValue(), 1e-9);
    }

    @Test
    @DisplayName("values outside the truncation limits are excluded, not clamped")
    void truncationExcludes() {
        var high = preprocessor.normalize(
                TestFixtures.builder("S3", "GLUCOSE", 750, Sex.MALE).age(57).build(),
                glucose, GatingDecision.clear());
        var low = preprocessor.normalize(
                TestFixtures.builder("S4", "GLUCOSE", 20, Sex.MALE).age(40).build(),
                glucose, GatingDecision.clear());

        assertFalse(high.included());
        assertTrue(high.reason().contains("outside truncation limits"));
        assertFalse(low.included());
    }

    @Test
    @DisplayName("a value exactly on a truncation limit is kept")
    void truncationBoundsAreInclusive() {
        assertTrue(preprocessor.normalize(
                TestFixtures.builder("S5", "GLUCOSE", 400, Sex.MALE).age(40).build(),
                glucose, GatingDecision.clear()).included());
    }

    @Test
    @DisplayName("a sample with no DOB cannot be assigned a stratum, so it is excluded")
    void missingDobExcluded() {
        var result = preprocessor.normalize(
                TestFixtures.builder("S6", "GLUCOSE", 99, Sex.MALE).noDateOfBirth().build(),
                glucose, GatingDecision.clear());

        assertFalse(result.included());
        assertTrue(result.reason().contains("missing date of birth"));
    }

    @Test
    @DisplayName("a hard- or soft-excluded sample never reaches normalization")
    void gatedSamplesExcluded() {
        var hard = preprocessor.normalize(
                TestFixtures.builder("S7", "GLUCOSE", 110, Sex.MALE).age(40).build(),
                glucose, new GatingDecision(true, true, List.of("C")));
        var soft = preprocessor.normalize(
                TestFixtures.builder("S8", "GLUCOSE", 92, Sex.MALE).age(43).build(),
                glucose, new GatingDecision(false, true, List.of("H")));

        assertFalse(hard.included());
        assertTrue(hard.reason().contains("hard-excluded"));
        assertFalse(soft.included());
        assertTrue(soft.reason().contains("excluded from trend"));
    }

    @Test
    @DisplayName("a stratum with no configured reference excludes the sample and names the gap")
    void missingStratumExcluded() {
        var result = preprocessor.normalize(
                TestFixtures.builder("S9", "FERRITIN", 40, Sex.FEMALE).age(30).build(),
                ferritin, GatingDecision.clear());

        assertFalse(result.included());
        assertTrue(result.reason().contains("no stratum reference configured"));
    }

    @Test
    @DisplayName("the ledger row records both the raw value and what it normalized to")
    void pointCarriesRawAndNormalized() {
        var sample = TestFixtures.builder("S10", "GLUCOSE", 95, Sex.MALE).age(40).build();
        var result = preprocessor.normalize(sample, glucose, GatingDecision.clear());
        var point = preprocessor.toPoint(sample, result, "BATCH-T");

        assertEquals(95.0, point.rawValue());
        assertEquals(1.0, point.normalizedValue(), 1e-9);
        assertEquals("BATCH-T", point.batchId());
        assertEquals("GLUCOSE|MALE|18-65", point.stratumKey());
    }
}
