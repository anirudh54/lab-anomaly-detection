package com.digiantaksh.labanomaly.support;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.model.FlagAction;
import com.digiantaksh.labanomaly.model.InstrumentFlagPolicy;
import com.digiantaksh.labanomaly.model.QcTarget;
import com.digiantaksh.labanomaly.model.ReferenceRange;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Sex;
import com.digiantaksh.labanomaly.model.StratumReference;
import com.digiantaksh.labanomaly.model.Transform;
import com.digiantaksh.labanomaly.model.TrendConfig;
import com.digiantaksh.labanomaly.model.TruncationType;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/**
 * A seeded {@link DataContext} over a temp directory, so every test starts from the same known
 * config without depending on the repository's own {@code data/} tree.
 */
public final class TestFixtures {

    /** Fixed collection instant, so ages in tests are stable rather than clock-dependent. */
    public static final Instant COLLECTED_AT = Instant.parse("2026-08-23T09:00:00Z");

    private TestFixtures() {}

    public static DataContext seededContext(Path root) {
        DataContext data = new DataContext(root);
        data.initialize();

        data.referenceRanges().table().replaceAll(List.of(
                new ReferenceRange("RR-GLU-M", "GLUCOSE", "MALE", 18, 65, 50, 350, 50, 700, "mg/dL", true),
                new ReferenceRange("RR-GLU-F", "GLUCOSE", "FEMALE", 18, 65, 50, 340, 50, 700, "mg/dL", true),
                new ReferenceRange("RR-GLU-ANY", "GLUCOSE", "ANY", 0, 200, 40, 400, 40, 800, "mg/dL", true),
                new ReferenceRange("RR-FER-M", "FERRITIN", "MALE", 18, 200, 5, 800, 5, 3000, "ng/mL", true)));

        data.stratumReferences().table().replaceAll(List.of(
                new StratumReference("SR-GLU-M", "GLUCOSE", "MALE", 18, 65, 95, 15, "fixture", true),
                new StratumReference("SR-GLU-F", "GLUCOSE", "FEMALE", 18, 65, 92, 14, "fixture", true),
                new StratumReference("SR-FER-M", "FERRITIN", "MALE", 18, 200, 120, 60, "fixture", true)));

        data.instrumentFlagPolicies().table().replaceAll(List.of(
                new InstrumentFlagPolicy("IFP-C", "C", "Clotted specimen", FlagAction.HARD_EXCLUDE,
                        true, Severity.CRITICAL, true),
                new InstrumentFlagPolicy("IFP-Q", "Q", "Quantity not sufficient", FlagAction.HARD_EXCLUDE,
                        true, Severity.CRITICAL, true),
                new InstrumentFlagPolicy("IFP-H", "H", "Haemolysis detected", FlagAction.SOFT_EXCLUDE_TREND,
                        true, Severity.WARNING, true),
                new InstrumentFlagPolicy("IFP-R", "R", "Rerun performed", FlagAction.INFO,
                        false, Severity.INFO, true)));

        data.trendConfigs().table().replaceAll(List.of(
                new TrendConfig("TC-GLU", "GLUCOSE", Transform.LINEAR, TruncationType.ABSOLUTE,
                        40, 400, 60, 60, 0.2, true),
                new TrendConfig("TC-FER", "FERRITIN", Transform.LOG, TruncationType.ABSOLUTE,
                        5, 800, 80, 80, 0.2, true)));

        data.qcTargets().table().replaceAll(List.of(
                new QcTarget("QT-GLU-L1", "GLUCOSE", "INSTR1", "LEVEL1", "", 80, 2.5, true),
                new QcTarget("QT-GLU-L2", "GLUCOSE", "INSTR1", "LEVEL2", "", 240, 7, true)));

        return data;
    }

    /** A sample whose age lands in the 18-65 band at {@link #COLLECTED_AT}. */
    public static SampleResult sample(String id, String test, double value, Sex sex) {
        return builder(id, test, value, sex).build();
    }

    public static Builder builder(String id, String test, double value, Sex sex) {
        return new Builder(id, test, value, sex);
    }

    /** Fluent builder, so each test states only the field it is actually exercising. */
    public static final class Builder {
        private final String id;
        private final String test;
        private final double value;
        private final Sex sex;
        private int repeatCount = 1;
        private double dilutionFactor = 1;
        private LocalDate dateOfBirth = COLLECTED_AT.atZone(ZoneOffset.UTC).toLocalDate().minusYears(40);
        private List<String> flags = List.of();
        private String instrument = "INSTR1";
        private String lot = "LOT4521";

        private Builder(String id, String test, double value, Sex sex) {
            this.id = id;
            this.test = test;
            this.value = value;
            this.sex = sex;
        }

        public Builder repeatCount(int v) {
            this.repeatCount = v;
            return this;
        }

        public Builder dilutionFactor(double v) {
            this.dilutionFactor = v;
            return this;
        }

        public Builder age(int years) {
            this.dateOfBirth = COLLECTED_AT.atZone(ZoneOffset.UTC).toLocalDate().minusYears(years).minusDays(1);
            return this;
        }

        public Builder noDateOfBirth() {
            this.dateOfBirth = null;
            return this;
        }

        public Builder flags(String... codes) {
            this.flags = List.of(codes);
            return this;
        }

        public Builder instrument(String v) {
            this.instrument = v;
            return this;
        }

        public Builder lot(String v) {
            this.lot = v;
            return this;
        }

        public SampleResult build() {
            return new SampleResult(id, test, value, repeatCount, dilutionFactor, instrument, lot,
                    dateOfBirth, sex, flags, COLLECTED_AT);
        }
    }
}
