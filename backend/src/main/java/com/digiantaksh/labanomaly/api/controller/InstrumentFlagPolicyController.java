package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.config.EditableCsvTable;
import com.digiantaksh.labanomaly.model.InstrumentFlagPolicy;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** CRUD over {@code data/reference/instrument_flag_policies.csv} — the pre-Tier-1 gate. */
@RestController
@RequestMapping("/api/config/instrument-flag-policies")
public class InstrumentFlagPolicyController extends ConfigCrudController<InstrumentFlagPolicy> {

    private final DataContext data;

    public InstrumentFlagPolicyController(DataContext data) {
        this.data = data;
    }

    @Override
    protected EditableCsvTable<InstrumentFlagPolicy> table() {
        return data.instrumentFlagPolicies().table();
    }

    @Override
    protected String resourceName() {
        return "instrument flag policy";
    }
}
