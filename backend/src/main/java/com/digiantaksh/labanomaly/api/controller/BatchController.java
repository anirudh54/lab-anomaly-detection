package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.api.NotFoundException;
import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.io.BatchData;
import com.digiantaksh.labanomaly.io.BatchFileReader;
import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.RuleExecution;
import com.digiantaksh.labanomaly.pipeline.BatchProcessor;
import com.digiantaksh.labanomaly.pipeline.BatchResult;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The Process Batch surface: upload a batch file, run the full pipeline, get the flags back and
 * download the report. Backs the UI's Process Batch page.
 */
@RestController
@RequestMapping("/api/batches")
public class BatchController {

    /** The response the UI renders: the pipeline's outcome without the ledger plumbing. */
    public record ProcessResponse(
            String batchId,
            String sourceName,
            int sampleCount,
            int qcCount,
            int trendPointsPooled,
            int checksExecuted,
            Map<String, Long> checksByOutcome,
            Map<String, Long> flagsByRule,
            List<Flag> flags,
            List<RuleExecution> executions,
            String reportFileName,
            Instant processedAt) {
    }

    private final DataContext data;
    private final BatchProcessor processor;
    private final BatchFileReader reader = new BatchFileReader();

    public BatchController(DataContext data, BatchProcessor processor) {
        this.data = data;
        this.processor = processor;
    }

    @PostMapping(value = "/process", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProcessResponse process(@RequestParam("file") MultipartFile file,
                                   @RequestParam(value = "batchId", required = false) String batchId) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("No batch file was uploaded");
        }

        String originalName = file.getOriginalFilename() == null ? "upload.csv" : file.getOriginalFilename();
        String resolvedBatchId = (batchId == null || batchId.isBlank())
                ? deriveBatchId(originalName) : batchId.trim();

        BatchData batch;
        try {
            batch = reader.read(file.getInputStream(), originalName, resolvedBatchId);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading uploaded batch " + originalName, e);
        }

        if (batch.totalRows() == 0) {
            throw new IllegalArgumentException(
                    "Batch file '" + originalName + "' contained no SAMPLE or QC rows");
        }

        BatchResult result = processor.process(batch);

        return new ProcessResponse(
                result.batchId(), result.sourceName(), result.sampleCount(), result.qcCount(),
                result.trendPointsAdded(), result.executions().size(),
                result.executionsByOutcome(), result.flagsByRule(),
                result.flags(), result.executions(),
                result.reportPath().getFileName().toString(), Instant.now());
    }

    /** Serves the generated {@code .xlsx} for a batch that has already been processed. */
    @GetMapping("/{batchId}/report")
    public ResponseEntity<Resource> report(@PathVariable String batchId) {
        Path report = data.reportsDir().resolve(batchId + "_flags.xlsx").normalize();
        if (!report.startsWith(data.reportsDir()) || !Files.exists(report)) {
            throw new NotFoundException("No report found for batch " + batchId);
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + report.getFileName() + "\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(new FileSystemResource(report));
    }

    /** Flags raised for one batch, read back from the immutable flags ledger. */
    @GetMapping("/{batchId}/flags")
    public List<Flag> flags(@PathVariable String batchId) {
        return data.flags().readAll().stream()
                .filter(f -> batchId.equals(f.batchId()))
                .toList();
    }

    private static String deriveBatchId(String fileName) {
        String base = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
