package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.config.EditableCsvTable;
import com.digiantaksh.labanomaly.model.ReferenceRange;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** CRUD over {@code data/reference/reference_ranges.csv} — the Tier 1 stratified ranges. */
@RestController
@RequestMapping("/api/config/reference-ranges")
public class ReferenceRangeController extends ConfigCrudController<ReferenceRange> {

    private final DataContext data;

    public ReferenceRangeController(DataContext data) {
        this.data = data;
    }

    @Override
    protected EditableCsvTable<ReferenceRange> table() {
        return data.referenceRanges().table();
    }

    @Override
    protected String resourceName() {
        return "reference range";
    }
}
