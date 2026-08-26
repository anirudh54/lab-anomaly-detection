package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.model.Baseline;
import com.digiantaksh.labanomaly.tuning.BaselineTuningService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

/**
 * The Tune Baseline surface: upload characterization data and run the ARL tuning harness from the
 * browser instead of the CLI. Identical code path to {@code BaselineTuner}, so the two produce
 * the same baseline from the same input.
 */
@RestController
@RequestMapping("/api/tuning")
public class TuningController {

    /** The tuning outcome plus the diagnostics a reviewer needs to judge whether to trust it. */
    public record TuningResponse(
            Baseline baseline,
            int rowsRead,
            int pooledValues,
            int excludedValues,
            Map<String, Integer> exclusionReasons,
            double targetArl0,
            String ledgerPath,
            String caveat) {
    }

    private static final String CAVEAT =
            "These control limits are only as good as the characterization data behind them. "
                    + "If that data was synthetic, re-run against a real historical export before "
                    + "relying on this baseline clinically.";

    private final BaselineTuningService service;

    public TuningController(BaselineTuningService service) {
        this.service = service;
    }

    @PostMapping(value = "/baselines", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TuningResponse tune(@RequestParam("file") MultipartFile file,
                               @RequestParam("testCode") String testCode,
                               @RequestParam("instrumentId") String instrumentId,
                               @RequestParam("reagentLot") String reagentLot,
                               @RequestParam("detectBias") double detectBias) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("No characterization file was uploaded");
        }
        if (detectBias <= 0) {
            throw new IllegalArgumentException(
                    "detectBias must be positive — it is the clinically meaningful bias to validate "
                            + "detection against, e.g. 0.08 for 8%");
        }

        String originalName = file.getOriginalFilename() == null
                ? "characterization.csv" : file.getOriginalFilename();

        BaselineTuningService.TuningReport report;
        try {
            report = service.tuneFromStream(file.getInputStream(), originalName,
                    testCode.toUpperCase(), instrumentId, reagentLot, detectBias);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading characterization upload " + originalName, e);
        }

        return new TuningResponse(report.baseline(), report.rowsRead(), report.pooledValues(),
                report.excludedValues(), report.exclusionReasons(), report.targetArl0(),
                report.ledgerPath().toString(), CAVEAT);
    }
}
