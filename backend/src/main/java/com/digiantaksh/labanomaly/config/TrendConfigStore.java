package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.model.TrendConfig;

import java.nio.file.Path;
import java.util.Optional;

/** CSV-backed store for per-test Tier 2 trend settings. */
public final class TrendConfigStore {

    private final EditableCsvTable<TrendConfig> table;

    public TrendConfigStore(Path referenceDir) {
        this.table = new EditableCsvTable<>(
                referenceDir.resolve("trend_config.csv"),
                ConfigCodecs.TREND_CONFIG,
                TrendConfig::id,
                (v, id) -> new TrendConfig(id, v.testCode(), v.transform(), v.truncationType(),
                        v.truncationLow(), v.truncationHigh(), v.windowSize(), v.minWindowVolume(),
                        v.ewmaLambda(), v.active()));
    }

    public EditableCsvTable<TrendConfig> table() {
        return table;
    }

    public Optional<TrendConfig> findFor(String testCode) {
        if (testCode == null || testCode.isBlank()) return Optional.empty();
        return table.findAll().stream()
                .filter(TrendConfig::active)
                .filter(c -> c.testCode().equalsIgnoreCase(testCode.trim()))
                .findFirst();
    }
}
