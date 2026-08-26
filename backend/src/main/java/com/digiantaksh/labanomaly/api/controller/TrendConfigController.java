package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.config.EditableCsvTable;
import com.digiantaksh.labanomaly.model.TrendConfig;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** CRUD over {@code data/reference/trend_config.csv} — per-test Tier 2 trend settings. */
@RestController
@RequestMapping("/api/config/trend-config")
public class TrendConfigController extends ConfigCrudController<TrendConfig> {

    private final DataContext data;

    public TrendConfigController(DataContext data) {
        this.data = data;
    }

    @Override
    protected EditableCsvTable<TrendConfig> table() {
        return data.trendConfigs().table();
    }

    @Override
    protected String resourceName() {
        return "trend config";
    }
}
