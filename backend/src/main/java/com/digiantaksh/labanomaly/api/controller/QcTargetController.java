package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.config.EditableCsvTable;
import com.digiantaksh.labanomaly.model.QcTarget;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** CRUD over {@code data/reference/qc_targets.csv} — assigned QC mean/SD per level. */
@RestController
@RequestMapping("/api/config/qc-targets")
public class QcTargetController extends ConfigCrudController<QcTarget> {

    private final DataContext data;

    public QcTargetController(DataContext data) {
        this.data = data;
    }

    @Override
    protected EditableCsvTable<QcTarget> table() {
        return data.qcTargets().table();
    }

    @Override
    protected String resourceName() {
        return "QC target";
    }
}
