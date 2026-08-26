package com.digiantaksh.labanomaly;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.io.BatchData;
import com.digiantaksh.labanomaly.io.BatchFileReader;
import com.digiantaksh.labanomaly.ledger.Ledger;
import com.digiantaksh.labanomaly.ledger.QcPointCodec;
import com.digiantaksh.labanomaly.ledger.TrendPointCodec;
import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.pipeline.BatchProcessor;
import com.digiantaksh.labanomaly.pipeline.BatchResult;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * CLI entry point.
 *
 * <pre>{@code
 * process <batchFile> <batchId> [dataRoot]   run the full pipeline over one batch
 * compact <dataRoot> [keepN]                 retention-compact every ledger (default 5000)
 * }</pre>
 */
public final class Main {

    private static final int DEFAULT_KEEP = 5000;

    public static void main(String[] args) {
        if (args.length == 0) {
            usage();
            System.exit(2);
            return;
        }

        try {
            switch (args[0].toLowerCase()) {
                case "process" -> process(args);
                case "compact" -> compact(args);
                default -> {
                    System.err.println("Unknown subcommand: " + args[0]);
                    usage();
                    System.exit(2);
                }
            }
        } catch (RuntimeException e) {
            System.err.println("Failed: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void process(String[] args) {
        if (args.length < 3) {
            System.err.println("Usage: process <batchFile> <batchId> [dataRoot]");
            System.exit(2);
            return;
        }
        Path file = Path.of(args[1]);
        String batchId = args[2];
        Path dataRoot = Path.of(args.length > 3 ? args[3] : "data");

        if (!Files.exists(file)) {
            System.err.println("Batch file not found: " + file);
            System.exit(1);
            return;
        }

        DataContext data = new DataContext(dataRoot);
        BatchData batch = new BatchFileReader().read(file, batchId);
        BatchResult result = new BatchProcessor(data).process(batch);
        printResult(data, result);
    }

    private static void printResult(DataContext data, BatchResult result) {
        System.out.println("Batch " + result.batchId() + "  (" + result.sourceName() + ")");
        System.out.println("  samples             " + result.sampleCount());
        System.out.println("  QC points           " + result.qcCount());
        System.out.println("  trend points pooled " + result.trendPointsAdded());
        System.out.println("  checks executed     " + result.executions().size());
        for (Map.Entry<String, Long> e : result.executionsByOutcome().entrySet()) {
            System.out.println("      " + pad(e.getKey()) + e.getValue());
        }
        System.out.println();

        List<Flag> flags = result.flags();
        if (flags.isEmpty()) {
            System.out.println("  No flags raised.");
        } else {
            System.out.println("  " + flags.size() + " flag(s) raised:");
            for (Flag f : flags) {
                System.out.printf("      [%s] %-22s %-8s %s%n",
                        f.severity(), f.ruleCode(), f.subjectId(), f.message());
            }
        }

        System.out.println();
        System.out.println("  flags ledger        " + data.flags().path());
        System.out.println("  audit ledger        " + data.audit().path());
        System.out.println("  report              " + result.reportPath());
    }

    /**
     * Retention compaction across every ledger under the data root.
     *
     * <p>Not wired into {@code process}: retention policy is a judgment call about how much
     * history a lab is required to keep, not something to apply silently on every batch.
     */
    private static void compact(String[] args) {
        Path dataRoot = Path.of(args.length > 1 ? args[1] : "data");
        int keep = args.length > 2 ? Integer.parseInt(args[2]) : DEFAULT_KEEP;

        DataContext data = new DataContext(dataRoot);
        data.initialize();

        System.out.println("Compacting ledgers under " + data.root() + " to the last " + keep + " rows each");
        int totalDropped = 0;

        totalDropped += report("flags/flags_log.csv", data.flags().compactKeepingLastN(keep));
        totalDropped += report("audit/rule_executions.csv", data.audit().compactKeepingLastN(keep));
        totalDropped += report("flag_reviews/flag_reviews.csv", data.flagReviews().compactKeepingLastN(keep));

        for (Path file : csvFilesIn(data.root().resolve("trend"))) {
            Ledger<?> ledger = new Ledger<>(file, new TrendPointCodec());
            totalDropped += report("trend/" + file.getFileName(), ledger.compactKeepingLastN(keep));
        }
        for (Path file : csvFilesIn(data.root().resolve("qc_history"))) {
            Ledger<?> ledger = new Ledger<>(file, new QcPointCodec());
            totalDropped += report("qc_history/" + file.getFileName(), ledger.compactKeepingLastN(keep));
        }

        System.out.println();
        System.out.println(totalDropped == 0
                ? "Nothing to drop — every ledger is already within the retention limit."
                : totalDropped + " row(s) dropped in total.");
    }

    private static int report(String label, int dropped) {
        System.out.printf("  %-40s %s%n", label,
                dropped == 0 ? "within limit" : dropped + " row(s) dropped");
        return dropped;
    }

    private static List<Path> csvFilesIn(Path dir) {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> out = new ArrayList<>(stream
                    .filter(p -> p.getFileName().toString().endsWith(".csv"))
                    .sorted()
                    .toList());
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed listing " + dir, e);
        }
    }

    private static String pad(String s) {
        return String.format("%-8s", s);
    }

    private static void usage() {
        System.err.println("""
                Lab Anomaly Detection

                Usage:
                  process <batchFile> <batchId> [dataRoot]   run the full pipeline over one batch
                  compact <dataRoot> [keepN]                 retention-compact every ledger (default 5000)

                Examples:
                  process data/input/BATCH-DEMO-001.csv BATCH-DEMO-001
                  compact data 5000
                """);
    }
}
