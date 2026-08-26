package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.model.ReferenceRange;
import com.digiantaksh.labanomaly.model.Sex;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** CSV-backed store for the Tier 1 stratified repeat/dilution ranges. */
public final class ReferenceRangeStore {

    private final EditableCsvTable<ReferenceRange> table;

    public ReferenceRangeStore(Path referenceDir) {
        this.table = new EditableCsvTable<>(
                referenceDir.resolve("reference_ranges.csv"),
                ConfigCodecs.REFERENCE_RANGE,
                ReferenceRange::id,
                (v, id) -> new ReferenceRange(id, v.testCode(), v.sex(), v.ageMinYears(), v.ageMaxYears(),
                        v.repeatLow(), v.repeatHigh(), v.dilutionLow(), v.dilutionHigh(), v.unit(), v.active()));
    }

    public EditableCsvTable<ReferenceRange> table() {
        return table;
    }

    /**
     * The stratum covering this test/age/sex, most specific first: a sex-specific row beats an
     * {@code ANY} row, and among equals the narrower age band wins.
     */
    public Optional<ReferenceRange> findFor(String testCode, int ageYears, Sex sex) {
        if (ageYears < 0) return Optional.empty();
        return table.findAll().stream()
                .filter(ReferenceRange::active)
                .filter(r -> r.covers(testCode, ageYears, sex))
                .min(Comparator
                        .comparingInt((ReferenceRange r) -> isAny(r.sex()) ? 1 : 0)
                        .thenComparingInt(r -> r.ageMaxYears() - r.ageMinYears()));
    }

    public List<ReferenceRange> findByTest(String testCode) {
        return table.findAll().stream().filter(r -> r.testCode().equalsIgnoreCase(testCode)).toList();
    }

    private static boolean isAny(String sex) {
        return sex == null || sex.isBlank() || "ANY".equalsIgnoreCase(sex);
    }
}
