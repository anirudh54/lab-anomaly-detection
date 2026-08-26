package com.digiantaksh.labanomaly.api.controller;

import com.digiantaksh.labanomaly.api.NotFoundException;
import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.ledger.BaselineCodec;
import com.digiantaksh.labanomaly.ledger.Ledger;
import com.digiantaksh.labanomaly.model.Baseline;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Read-only view over the baseline ledgers.
 *
 * <p>There is deliberately no write endpoint here. Baselines are produced by the tuning harness
 * and appended, never hand-edited: a control limit that nobody validated against an ARL estimate
 * is a number with no meaning, and letting the UI set one directly would make the ledger's audit
 * history a record of guesses.
 */
@RestController
@RequestMapping("/api/baselines")
public class BaselineController {

    /** One baseline row plus whether it is the version currently in force for its key. */
    public record BaselineView(Baseline baseline, boolean inForce, String ledgerFile) {
    }

    private final DataContext data;

    public BaselineController(DataContext data) {
        this.data = data;
    }

    /** Every baseline version across every test/instrument/lot, newest first within each key. */
    @GetMapping
    public List<BaselineView> list(@RequestParam(value = "testCode", required = false) String testCode) {
        List<BaselineView> out = new ArrayList<>();

        for (Path file : baselineFiles()) {
            List<Baseline> rows = new Ledger<>(file, new BaselineCodec()).readAll();
            if (rows.isEmpty()) continue;

            Baseline inForce = rows.stream()
                    .max(Comparator.comparing(b -> b.effectiveFrom() == null
                            ? java.time.Instant.EPOCH : b.effectiveFrom()))
                    .orElse(null);

            rows.stream()
                    .filter(b -> testCode == null || testCode.isBlank() || b.testCode().equalsIgnoreCase(testCode))
                    .sorted(Comparator.comparing((Baseline b) -> b.effectiveFrom() == null
                            ? java.time.Instant.EPOCH : b.effectiveFrom()).reversed())
                    .forEach(b -> out.add(new BaselineView(b, b == inForce, file.getFileName().toString())));
        }
        return out;
    }

    /** The baseline the trend evaluator would use right now for this key. */
    @GetMapping("/current")
    public Baseline current(@RequestParam String testCode,
                            @RequestParam String instrumentId,
                            @RequestParam(defaultValue = "") String reagentLot) {
        return data.currentBaseline(testCode, instrumentId, reagentLot)
                .orElseThrow(() -> new NotFoundException("No baseline in force for test=" + testCode
                        + " instrument=" + instrumentId + " lot=" + reagentLot));
    }

    private List<Path> baselineFiles() {
        Path dir = data.root().resolve("baselines");
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(p -> p.getFileName().toString().endsWith(".csv")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed listing baselines under " + dir, e);
        }
    }
}
