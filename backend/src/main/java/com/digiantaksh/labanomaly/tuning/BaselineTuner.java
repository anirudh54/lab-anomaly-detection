package com.digiantaksh.labanomaly.tuning;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.Baseline;

import java.nio.file.Path;
import java.util.Map;

/**
 * CLI entry point for baseline tuning.
 *
 * <pre>{@code
 * BaselineTuner <characterization.csv> <TEST> <INSTRUMENT> <REAGENT_LOT> <detectBias> [dataRoot]
 * }</pre>
 *
 * <p>{@code detectBias} is the clinically meaningful bias to validate detection against — e.g.
 * {@code 0.08} for 8% — applied additively in log-ratio space for LOG-transformed tests and
 * multiplicatively for LINEAR ones.
 *
 * <p>Baselines are append-only. This never edits an existing row: it appends a new one with a
 * later {@code effectiveFrom}, which supersedes the previous baseline while leaving the full
 * version history in the ledger for audit.
 */
public final class BaselineTuner {

    public static void main(String[] args) {
        if (args.length < 5) {
            System.err.println("""
                    Usage:
                      BaselineTuner <characterization.csv> <TEST> <INSTRUMENT> <REAGENT_LOT> <detectBias> [dataRoot]

                    Example:
                      BaselineTuner data/characterization/GLUCOSE_reference_period.csv GLUCOSE INSTR1 LOT4521 0.08
                    """);
            System.exit(2);
            return;
        }

        Path file = Path.of(args[0]);
        String testCode = args[1].toUpperCase();
        String instrumentId = args[2];
        String reagentLot = args[3];
        double detectBias = Double.parseDouble(args[4]);
        Path dataRoot = Path.of(args.length > 5 ? args[5] : "data");

        DataContext data = new DataContext(dataRoot);
        BaselineTuningService service = new BaselineTuningService(data);

        try {
            var report = service.tuneFromFile(file, testCode, instrumentId, reagentLot, detectBias);
            print(report);
        } catch (RuntimeException e) {
            System.err.println("Tuning failed: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void print(BaselineTuningService.TuningReport report) {
        Baseline b = report.baseline();
        System.out.println("Baseline tuned and appended");
        System.out.println("  ledger            " + report.ledgerPath());
        System.out.println("  baseline id       " + b.baselineId());
        System.out.println("  key               " + b.testCode() + " / " + b.instrumentId() + " / " + b.reagentLot());
        System.out.println();
        System.out.println("  rows read         " + report.rowsRead());
        System.out.println("  pooled values     " + report.pooledValues());
        System.out.println("  excluded          " + report.excludedValues());
        for (Map.Entry<String, Integer> e : report.exclusionReasons().entrySet()) {
            System.out.println("      " + e.getValue() + "  " + e.getKey());
        }
        System.out.println();
        System.out.printf("  centre            %.6f%n", b.center());
        System.out.printf("  sigma             %.6f%n", b.sigma());
        System.out.println("  window size       " + b.windowSize());
        System.out.printf("  control limit Z   %.4f  (target ARL0 %.0f)%n", b.controlLimitZ(), report.targetArl0());
        System.out.printf("  ARL0              %.1f batches between false alarms%n", b.arl0());
        System.out.printf("  ARL1              %.1f batches to detect a %+.1f%% bias%n",
                b.arl1(), b.detectBias() * 100.0);
        System.out.println("  effective from    " + b.effectiveFrom());
        System.out.println();
        System.out.println("NOTE: these limits are only as good as the characterization data behind them.");
        System.out.println("      If that data was synthetic, re-run against a real historical export");
        System.out.println("      before relying on this baseline clinically.");
    }
}
