package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.model.Sex;
import com.digiantaksh.labanomaly.model.StratumReference;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** CSV-backed store for the Tier 2 demographic normalization references. */
public final class StratumReferenceStore {

    private final EditableCsvTable<StratumReference> table;

    public StratumReferenceStore(Path referenceDir) {
        this.table = new EditableCsvTable<>(
                referenceDir.resolve("stratum_references.csv"),
                ConfigCodecs.STRATUM_REFERENCE,
                StratumReference::id,
                (v, id) -> new StratumReference(id, v.testCode(), v.sex(), v.ageMinYears(), v.ageMaxYears(),
                        v.referenceMedian(), v.referenceSd(), v.source(), v.active()));
    }

    public EditableCsvTable<StratumReference> table() {
        return table;
    }

    /** Same specificity ordering as {@link ReferenceRangeStore#findFor}. */
    public Optional<StratumReference> findFor(String testCode, int ageYears, Sex sex) {
        if (ageYears < 0) return Optional.empty();
        return table.findAll().stream()
                .filter(StratumReference::active)
                .filter(r -> r.covers(testCode, ageYears, sex))
                .min(Comparator
                        .comparingInt((StratumReference r) -> isAny(r.sex()) ? 1 : 0)
                        .thenComparingInt(r -> r.ageMaxYears() - r.ageMinYears()));
    }

    public List<StratumReference> findByTest(String testCode) {
        return table.findAll().stream().filter(r -> r.testCode().equalsIgnoreCase(testCode)).toList();
    }

    private static boolean isAny(String sex) {
        return sex == null || sex.isBlank() || "ANY".equalsIgnoreCase(sex);
    }
}
