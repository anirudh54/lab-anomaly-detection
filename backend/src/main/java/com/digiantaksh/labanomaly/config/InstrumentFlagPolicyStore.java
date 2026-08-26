package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.model.InstrumentFlagPolicy;

import java.nio.file.Path;
import java.util.Optional;

/** CSV-backed store for what each instrument/result flag code does to a sample. */
public final class InstrumentFlagPolicyStore {

    private final EditableCsvTable<InstrumentFlagPolicy> table;

    public InstrumentFlagPolicyStore(Path referenceDir) {
        this.table = new EditableCsvTable<>(
                referenceDir.resolve("instrument_flag_policies.csv"),
                ConfigCodecs.INSTRUMENT_FLAG_POLICY,
                InstrumentFlagPolicy::id,
                (v, id) -> new InstrumentFlagPolicy(id, v.flagCode(), v.description(), v.action(),
                        v.raiseFlag(), v.severity(), v.active()));
    }

    public EditableCsvTable<InstrumentFlagPolicy> table() {
        return table;
    }

    public Optional<InstrumentFlagPolicy> findByCode(String flagCode) {
        if (flagCode == null || flagCode.isBlank()) return Optional.empty();
        String code = flagCode.trim().toUpperCase();
        return table.findAll().stream()
                .filter(InstrumentFlagPolicy::active)
                .filter(p -> p.flagCode().equalsIgnoreCase(code))
                .findFirst();
    }
}
