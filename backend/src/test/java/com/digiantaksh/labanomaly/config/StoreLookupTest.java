package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.model.QcTarget;
import com.digiantaksh.labanomaly.model.ReferenceRange;
import com.digiantaksh.labanomaly.model.Sex;
import com.digiantaksh.labanomaly.model.StratumReference;
import com.digiantaksh.labanomaly.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreLookupTest {

    @TempDir
    Path tmp;

    private DataContext data;

    @BeforeEach
    void setUp() {
        data = TestFixtures.seededContext(tmp);
    }

    @Test
    @DisplayName("a sex-specific stratum wins over an ANY stratum covering the same age")
    void prefersSexSpecificStratum() {
        ReferenceRange found = data.referenceRanges().findFor("GLUCOSE", 40, Sex.MALE).orElseThrow();
        assertEquals("RR-GLU-M", found.id());
    }

    @Test
    @DisplayName("an age outside every specific band falls back to the ANY band that covers it")
    void fallsBackToAnyBand() {
        ReferenceRange found = data.referenceRanges().findFor("GLUCOSE", 70, Sex.MALE).orElseThrow();
        assertEquals("RR-GLU-ANY", found.id());
    }

    @Test
    @DisplayName("age bands are inclusive at the low bound and exclusive at the high bound")
    void ageBandBoundaries() {
        assertEquals("RR-GLU-M", data.referenceRanges().findFor("GLUCOSE", 18, Sex.MALE).orElseThrow().id());
        assertEquals("RR-GLU-ANY", data.referenceRanges().findFor("GLUCOSE", 65, Sex.MALE).orElseThrow().id());
    }

    @Test
    @DisplayName("an unknown age (missing DOB, encoded as -1) matches nothing")
    void unknownAgeMatchesNothing() {
        assertTrue(data.referenceRanges().findFor("GLUCOSE", -1, Sex.MALE).isEmpty());
        assertTrue(data.stratumReferences().findFor("GLUCOSE", -1, Sex.MALE).isEmpty());
    }

    @Test
    @DisplayName("stratum keys identify the demographic band a value was normalized against")
    void stratumKeyIdentifiesBand() {
        StratumReference found = data.stratumReferences().findFor("GLUCOSE", 40, Sex.FEMALE).orElseThrow();
        assertEquals("GLUCOSE|FEMALE|18-65", found.stratumKey());
    }

    @Test
    @DisplayName("a lot-specific QC target wins over the lot-agnostic one")
    void prefersLotSpecificQcTarget() {
        data.qcTargets().table().replaceAll(List.of(
                new QcTarget("QT-ANY", "GLUCOSE", "INSTR1", "LEVEL1", "", 80, 2.5, true),
                new QcTarget("QT-LOT", "GLUCOSE", "INSTR1", "LEVEL1", "LOT9", 81, 2.1, true)));

        assertEquals("QT-LOT",
                data.qcTargets().findFor("GLUCOSE", "INSTR1", "LEVEL1", "LOT9").orElseThrow().id());
        assertEquals("QT-ANY",
                data.qcTargets().findFor("GLUCOSE", "INSTR1", "LEVEL1", "LOT-OTHER").orElseThrow().id());
    }

    @Test
    @DisplayName("inactive rows are invisible to the rule engines")
    void inactiveRowsAreIgnored() {
        data.referenceRanges().table().replaceAll(List.of(
                new ReferenceRange("RR-OFF", "GLUCOSE", "MALE", 18, 65, 50, 350, 50, 700, "mg/dL", false)));

        assertTrue(data.referenceRanges().findFor("GLUCOSE", 40, Sex.MALE).isEmpty());
    }
}
