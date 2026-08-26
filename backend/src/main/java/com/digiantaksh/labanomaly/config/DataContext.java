package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.ledger.BaselineCodec;
import com.digiantaksh.labanomaly.ledger.FlagCodec;
import com.digiantaksh.labanomaly.ledger.FlagReviewCodec;
import com.digiantaksh.labanomaly.ledger.Ledger;
import com.digiantaksh.labanomaly.ledger.QcPointCodec;
import com.digiantaksh.labanomaly.ledger.RuleExecutionCodec;
import com.digiantaksh.labanomaly.ledger.TrendPointCodec;
import com.digiantaksh.labanomaly.model.Baseline;
import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.FlagReview;
import com.digiantaksh.labanomaly.model.QcPoint;
import com.digiantaksh.labanomaly.model.RuleExecution;
import com.digiantaksh.labanomaly.model.TrendPoint;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The single handle onto everything under {@code data/}: the five config tables plus every
 * ledger. Both entry points — the {@code Main} CLI and the Spring Boot API — build one of these
 * and share it, which is what keeps the two surfaces genuinely equivalent.
 *
 * <p>Per-test and per-key ledgers ({@code trend/}, {@code qc_history/}, {@code baselines/}) are
 * created lazily and cached, so each distinct file is backed by exactly one {@link Ledger}
 * instance and therefore by one lock.
 */
public final class DataContext {

    private final Path root;

    private final ReferenceRangeStore referenceRanges;
    private final StratumReferenceStore stratumReferences;
    private final InstrumentFlagPolicyStore instrumentFlagPolicies;
    private final TrendConfigStore trendConfigs;
    private final QcTargetStore qcTargets;

    private final Ledger<Flag> flags;
    private final Ledger<RuleExecution> audit;
    private final Ledger<FlagReview> flagReviews;

    private final Map<String, Ledger<TrendPoint>> trendLedgers = new ConcurrentHashMap<>();
    private final Map<String, Ledger<QcPoint>> qcLedgers = new ConcurrentHashMap<>();
    private final Map<String, Ledger<Baseline>> baselineLedgers = new ConcurrentHashMap<>();

    public DataContext(Path root) {
        this.root = root.toAbsolutePath().normalize();
        Path reference = this.root.resolve("reference");

        this.referenceRanges = new ReferenceRangeStore(reference);
        this.stratumReferences = new StratumReferenceStore(reference);
        this.instrumentFlagPolicies = new InstrumentFlagPolicyStore(reference);
        this.trendConfigs = new TrendConfigStore(reference);
        this.qcTargets = new QcTargetStore(reference);

        this.flags = new Ledger<>(this.root.resolve("flags").resolve("flags_log.csv"), new FlagCodec());
        this.audit = new Ledger<>(this.root.resolve("audit").resolve("rule_executions.csv"), new RuleExecutionCodec());
        this.flagReviews = new Ledger<>(this.root.resolve("flag_reviews").resolve("flag_reviews.csv"), new FlagReviewCodec());
    }

    public Path root() {
        return root;
    }

    public Path inputDir() {
        return root.resolve("input");
    }

    public Path reportsDir() {
        return root.resolve("reports");
    }

    public Path characterizationDir() {
        return root.resolve("characterization");
    }

    public ReferenceRangeStore referenceRanges() {
        return referenceRanges;
    }

    public StratumReferenceStore stratumReferences() {
        return stratumReferences;
    }

    public InstrumentFlagPolicyStore instrumentFlagPolicies() {
        return instrumentFlagPolicies;
    }

    public TrendConfigStore trendConfigs() {
        return trendConfigs;
    }

    public QcTargetStore qcTargets() {
        return qcTargets;
    }

    public Ledger<Flag> flags() {
        return flags;
    }

    public Ledger<RuleExecution> audit() {
        return audit;
    }

    public Ledger<FlagReview> flagReviews() {
        return flagReviews;
    }

    public Ledger<TrendPoint> trendLedger(String testCode) {
        String key = safe(testCode);
        return trendLedgers.computeIfAbsent(key, k ->
                new Ledger<>(root.resolve("trend").resolve(k + ".csv"), new TrendPointCodec()));
    }

    public Ledger<QcPoint> qcHistoryLedger(String testCode, String instrumentId, String level) {
        String key = safe(testCode) + "__" + safe(instrumentId) + "__" + safe(level);
        return qcLedgers.computeIfAbsent(key, k ->
                new Ledger<>(root.resolve("qc_history").resolve(k + ".csv"), new QcPointCodec()));
    }

    public Ledger<Baseline> baselineLedger(String testCode, String instrumentId, String reagentLot) {
        String key = safe(testCode) + "__" + safe(instrumentId) + "__" + safe(reagentLot);
        return baselineLedgers.computeIfAbsent(key, k ->
                new Ledger<>(root.resolve("baselines").resolve(k + ".csv"), new BaselineCodec()));
    }

    /**
     * The baseline in force for this test/instrument/lot: the latest row whose
     * {@code effectiveFrom} is not in the future. Because baselines are append-only, a tuned row
     * supersedes the placeholder simply by being effective later — the placeholder stays in the
     * ledger for audit.
     */
    public Optional<Baseline> currentBaseline(String testCode, String instrumentId, String reagentLot) {
        Instant now = Instant.now();
        return baselineLedger(testCode, instrumentId, reagentLot).readAll().stream()
                .filter(b -> b.effectiveFrom() == null || !b.effectiveFrom().isAfter(now))
                .max(Comparator.comparing(b -> b.effectiveFrom() == null ? Instant.EPOCH : b.effectiveFrom()));
    }

    /** Creates the whole {@code data/} tree and every always-present ledger and config table. */
    public void initialize() {
        try {
            for (String dir : new String[]{"input", "characterization", "reference", "baselines",
                    "trend", "qc_history", "flags", "flag_reviews", "audit", "reports"}) {
                Files.createDirectories(root.resolve(dir));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed creating data tree under " + root, e);
        }
        flags.ensureExists();
        audit.ensureExists();
        flagReviews.ensureExists();
        referenceRanges.table().ensureExists();
        stratumReferences.table().ensureExists();
        instrumentFlagPolicies.table().ensureExists();
        trendConfigs.table().ensureExists();
        qcTargets.table().ensureExists();
    }

    /** Makes a key safe to use as a filename component. */
    static String safe(String raw) {
        if (raw == null || raw.isBlank()) return "UNKNOWN";
        return raw.trim().toUpperCase().replaceAll("[^A-Z0-9._-]", "_");
    }
}
