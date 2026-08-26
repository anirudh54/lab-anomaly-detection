package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.config.EditableCsvTable;
import com.digiantaksh.labanomaly.model.StratumReference;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** CRUD over {@code data/reference/stratum_references.csv} — the Tier 2 normalization medians. */
@RestController
@RequestMapping("/api/config/stratum-references")
public class StratumReferenceController extends ConfigCrudController<StratumReference> {

    private final DataContext data;

    public StratumReferenceController(DataContext data) {
        this.data = data;
    }

    @Override
    protected EditableCsvTable<StratumReference> table() {
        return data.stratumReferences().table();
    }

    @Override
    protected String resourceName() {
        return "stratum reference";
    }
}
