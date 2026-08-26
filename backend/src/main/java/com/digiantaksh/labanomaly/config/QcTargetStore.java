package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.model.QcTarget;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.Optional;

/** CSV-backed store for assigned QC mean/SD per material level. */
public final class QcTargetStore {

    private final EditableCsvTable<QcTarget> table;

    public QcTargetStore(Path referenceDir) {
        this.table = new EditableCsvTable<>(
                referenceDir.resolve("qc_targets.csv"),
                ConfigCodecs.QC_TARGET,
                QcTarget::id,
                (v, id) -> new QcTarget(id, v.testCode(), v.instrumentId(), v.level(), v.reagentLot(),
                        v.targetMean(), v.targetSd(), v.active()));
    }

    public EditableCsvTable<QcTarget> table() {
        return table;
    }

    /**
     * The target for this test/instrument/level. A lot-specific row wins over a lot-agnostic one,
     * so a new reagent lot can carry its own assigned values without disturbing the general row.
     */
    public Optional<QcTarget> findFor(String testCode, String instrumentId, String level, String reagentLot) {
        return table.findAll().stream()
                .filter(QcTarget::active)
                .filter(t -> t.testCode().equalsIgnoreCase(nz(testCode)))
                .filter(t -> t.instrumentId().equalsIgnoreCase(nz(instrumentId)))
                .filter(t -> t.level().equalsIgnoreCase(nz(level)))
                .filter(t -> t.reagentLot().isBlank() || t.reagentLot().equalsIgnoreCase(nz(reagentLot)))
                .min(Comparator.comparingInt(t -> t.reagentLot().isBlank() ? 1 : 0));
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}
