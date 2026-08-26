package com.digiantaksh.labanomaly.tuning;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.ledger.Csv;
import com.digiantaksh.labanomaly.model.StratumReference;
import com.digiantaksh.labanomaly.model.Transform;
import com.digiantaksh.labanomaly.model.TrendConfig;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Random;

/**
 * Generates a synthetic reference-period file in the ordinary batch CSV format.
 *
 * <p><strong>SYNTHETIC DATA ONLY.</strong> This exists so the tuning pipeline can be exercised and
 * tested end to end before real data is available. The values it produces are drawn from the
 * configured stratum references by construction, which means a baseline tuned from them will look
 * clean and mean nothing clinically — the data cannot tell you about your analytical process
 * because it did not come from your analytical process. Skip this step entirely once you have a
 * real historical export, and re-run {@link BaselineTuner} against that instead.
 *
 * <p>The generator deliberately includes a small proportion of pathological values and of
 * missing-DOB rows, so the exclusion paths in {@code TrendPreprocessor} are exercised rather than
 * bypassed by unrealistically tidy input.
 *
 * <pre>{@code
 * SyntheticCharacterizationGenerator <TEST> <output.csv> <count> <seed> [dataRoot]
 * }</pre>
 */
public final class SyntheticCharacterizationGenerator {

    /** Proportion of rows drawn from well outside the reference distribution. */
    private static final double PATHOLOGICAL_RATE = 0.03;

    /** Proportion of rows with no date of birth, as real exports invariably contain. */
    private static final double MISSING_DOB_RATE = 0.01;

    /** Length of the simulated reference period. */
    private static final int PERIOD_DAYS = 90;

    private static final String HEADER = "record_type,sample_id,test_code,value,repeat_count,"
            + "dilution_factor,level,instrument_id,reagent_lot,date_of_birth,sex,instrument_flags,timestamp";

    public static void main(String[] args) {
        if (args.length < 4) {
            System.err.println("""
                    Usage:
                      SyntheticCharacterizationGenerator <TEST> <output.csv> <count> <seed> [dataRoot]

                    Example:
                      SyntheticCharacterizationGenerator GLUCOSE data/characterization/GLUCOSE_reference_period.csv 3000 7

                    SYNTHETIC DATA ONLY -- see the class javadoc. Baselines tuned from this output
                    are mechanically valid and clinically meaningless.
                    """);
            System.exit(2);
            return;
        }

        String testCode = args[0].toUpperCase();
        Path output = Path.of(args[1]);
        int count = Integer.parseInt(args[2]);
        long seed = Long.parseLong(args[3]);
        Path dataRoot = Path.of(args.length > 4 ? args[4] : "data");

        DataContext data = new DataContext(dataRoot);
        data.initialize();

        try {
            int written = new SyntheticCharacterizationGenerator().generate(data, testCode, output, count, seed);
            System.out.println("Wrote " + written + " synthetic " + testCode + " rows to " + output);
            System.out.println();
            System.out.println("SYNTHETIC DATA ONLY. A baseline tuned from this file exercises the harness");
            System.out.println("correctly but says nothing about your analytical process. Replace it with a");
            System.out.println("real historical export before trusting the resulting control limits.");
        } catch (RuntimeException e) {
            System.err.println("Generation failed: " + e.getMessage());
            System.exit(1);
        }
    }

    public int generate(DataContext data, String testCode, Path output, int count, long seed) {
        List<StratumReference> strata = data.stratumReferences().findByTest(testCode).stream()
                .filter(StratumReference::active)
                .toList();
        if (strata.isEmpty()) {
            throw new IllegalStateException("No active stratum references for test " + testCode
                    + " — configure them before generating characterization data");
        }

        TrendConfig config = data.trendConfigs().findFor(testCode).orElseThrow(() ->
                new IllegalStateException("No active trend config for test " + testCode));

        Random random = new Random(seed);
        Instant periodEnd = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant periodStart = periodEnd.minus(PERIOD_DAYS, ChronoUnit.DAYS);

        try {
            Path parent = output.getParent();
            if (parent != null) Files.createDirectories(parent);

            try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
                w.write(HEADER);
                w.write('\n');

                for (int i = 0; i < count; i++) {
                    StratumReference stratum = strata.get(random.nextInt(strata.size()));
                    Instant collected = periodStart.plusSeconds(
                            (long) (random.nextDouble() * (periodEnd.getEpochSecond() - periodStart.getEpochSecond())));

                    boolean missingDob = random.nextDouble() < MISSING_DOB_RATE;
                    String dob = missingDob ? "" : dobFor(stratum, collected, random).toString();
                    String sex = resolveSex(stratum, random);
                    double value = drawValue(stratum, config, random);

                    w.write(Csv.toLine(List.of(
                            "SAMPLE",
                            String.format("CHR-%06d", i + 1),
                            testCode,
                            format(value),
                            "1",
                            "1",
                            "",
                            "INSTR1",
                            "LOT-REF",
                            dob,
                            sex,
                            "",
                            collected.toString())));
                    w.write('\n');
                }
            }
            return count;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed writing characterization file " + output, e);
        }
    }

    /**
     * Draws one value for a stratum. The bulk of the distribution is centred on the stratum median
     * with its configured dispersion; a small tail is drawn far outside it, standing in for the
     * frankly pathological results that truncation exists to remove.
     */
    private double drawValue(StratumReference stratum, TrendConfig config, Random random) {
        double median = stratum.referenceMedian();
        double cv = stratum.referenceSd() > 0 ? stratum.referenceSd() / median : 0.15;

        if (random.nextDouble() < PATHOLOGICAL_RATE) {
            double factor = random.nextBoolean() ? 2.5 + random.nextDouble() * 3.0
                    : 0.15 + random.nextDouble() * 0.2;
            return round(median * factor);
        }

        double draw = config.transform() == Transform.LOG
                ? median * Math.exp(random.nextGaussian() * cv)
                : median * (1.0 + random.nextGaussian() * cv);

        return round(Math.max(draw, median * 0.05));
    }

    private LocalDate dobFor(StratumReference stratum, Instant collected, Random random) {
        int minAge = Math.max(stratum.ageMinYears(), 0);
        int maxAge = Math.min(stratum.ageMaxYears(), 100);
        if (maxAge <= minAge) maxAge = minAge + 1;
        int age = minAge + random.nextInt(maxAge - minAge);
        LocalDate collectedDate = collected.atZone(ZoneOffset.UTC).toLocalDate();
        // Back off one extra day so the resulting whole-year age lands inside the band.
        return collectedDate.minusYears(age).minusDays(1 + random.nextInt(300));
    }

    private String resolveSex(StratumReference stratum, Random random) {
        String configured = stratum.sex();
        if (configured == null || configured.isBlank() || "ANY".equalsIgnoreCase(configured)) {
            return random.nextBoolean() ? "MALE" : "FEMALE";
        }
        return configured.toUpperCase();
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    private static String format(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
