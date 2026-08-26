package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.ledger.Csv;
import com.digiantaksh.labanomaly.ledger.RowCodec;
import com.digiantaksh.labanomaly.model.FlagAction;
import com.digiantaksh.labanomaly.model.InstrumentFlagPolicy;
import com.digiantaksh.labanomaly.model.QcTarget;
import com.digiantaksh.labanomaly.model.ReferenceRange;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.StratumReference;
import com.digiantaksh.labanomaly.model.Transform;
import com.digiantaksh.labanomaly.model.TrendConfig;
import com.digiantaksh.labanomaly.model.TruncationType;

import java.util.List;

/**
 * Codecs for the five {@code data/reference/*.csv} config tables.
 *
 * <p>Each carries a stable {@code id} first column so the UI and the config API can address
 * individual rows; see {@link EditableCsvTable}.
 */
public final class ConfigCodecs {

    private ConfigCodecs() {}

    public static final RowCodec<ReferenceRange> REFERENCE_RANGE = new RowCodec<>() {
        @Override
        public List<String> header() {
            return List.of("id", "test_code", "sex", "age_min_years", "age_max_years",
                    "repeat_low", "repeat_high", "dilution_low", "dilution_high", "unit", "active");
        }

        @Override
        public List<String> toRow(ReferenceRange v) {
            return List.of(Csv.fmt(v.id()), Csv.fmt(v.testCode()), Csv.fmt(v.sex()),
                    Csv.fmt(v.ageMinYears()), Csv.fmt(v.ageMaxYears()),
                    Csv.fmt(v.repeatLow()), Csv.fmt(v.repeatHigh()),
                    Csv.fmt(v.dilutionLow()), Csv.fmt(v.dilutionHigh()),
                    Csv.fmt(v.unit()), Csv.fmt(v.active()));
        }

        @Override
        public ReferenceRange fromRow(List<String> r) {
            return new ReferenceRange(Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2),
                    Csv.intg(r, 3, 0), Csv.intg(r, 4, 200),
                    Csv.dbl(r, 5, Double.NEGATIVE_INFINITY), Csv.dbl(r, 6, Double.POSITIVE_INFINITY),
                    Csv.dbl(r, 7, Double.NEGATIVE_INFINITY), Csv.dbl(r, 8, Double.POSITIVE_INFINITY),
                    Csv.str(r, 9), Csv.bool(r, 10, true));
        }
    };

    public static final RowCodec<StratumReference> STRATUM_REFERENCE = new RowCodec<>() {
        @Override
        public List<String> header() {
            return List.of("id", "test_code", "sex", "age_min_years", "age_max_years",
                    "reference_median", "reference_sd", "source", "active");
        }

        @Override
        public List<String> toRow(StratumReference v) {
            return List.of(Csv.fmt(v.id()), Csv.fmt(v.testCode()), Csv.fmt(v.sex()),
                    Csv.fmt(v.ageMinYears()), Csv.fmt(v.ageMaxYears()),
                    Csv.fmt(v.referenceMedian()), Csv.fmt(v.referenceSd()),
                    Csv.fmt(v.source()), Csv.fmt(v.active()));
        }

        @Override
        public StratumReference fromRow(List<String> r) {
            return new StratumReference(Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2),
                    Csv.intg(r, 3, 0), Csv.intg(r, 4, 200),
                    Csv.dbl(r, 5, Double.NaN), Csv.dbl(r, 6, Double.NaN),
                    Csv.str(r, 7), Csv.bool(r, 8, true));
        }
    };

    public static final RowCodec<InstrumentFlagPolicy> INSTRUMENT_FLAG_POLICY = new RowCodec<>() {
        @Override
        public List<String> header() {
            return List.of("id", "flag_code", "description", "action", "raise_flag", "severity", "active");
        }

        @Override
        public List<String> toRow(InstrumentFlagPolicy v) {
            return List.of(Csv.fmt(v.id()), Csv.fmt(v.flagCode()), Csv.fmt(v.description()),
                    Csv.fmt(v.action()), Csv.fmt(v.raiseFlag()), Csv.fmt(v.severity()), Csv.fmt(v.active()));
        }

        @Override
        public InstrumentFlagPolicy fromRow(List<String> r) {
            String sev = Csv.str(r, 5);
            return new InstrumentFlagPolicy(Csv.str(r, 0), Csv.str(r, 1).toUpperCase(), Csv.str(r, 2),
                    FlagAction.parse(Csv.str(r, 3)), Csv.bool(r, 4, true),
                    sev.isEmpty() ? Severity.WARNING : Severity.valueOf(sev.toUpperCase()),
                    Csv.bool(r, 6, true));
        }
    };

    public static final RowCodec<TrendConfig> TREND_CONFIG = new RowCodec<>() {
        @Override
        public List<String> header() {
            return List.of("id", "test_code", "transform", "truncation_type", "truncation_low",
                    "truncation_high", "window_size", "min_window_volume", "ewma_lambda", "active");
        }

        @Override
        public List<String> toRow(TrendConfig v) {
            return List.of(Csv.fmt(v.id()), Csv.fmt(v.testCode()), Csv.fmt(v.transform()),
                    Csv.fmt(v.truncationType()), Csv.fmt(v.truncationLow()), Csv.fmt(v.truncationHigh()),
                    Csv.fmt(v.windowSize()), Csv.fmt(v.minWindowVolume()), Csv.fmt(v.ewmaLambda()),
                    Csv.fmt(v.active()));
        }

        @Override
        public TrendConfig fromRow(List<String> r) {
            return new TrendConfig(Csv.str(r, 0), Csv.str(r, 1),
                    Transform.parse(Csv.str(r, 2)), TruncationType.parse(Csv.str(r, 3)),
                    Csv.dbl(r, 4, Double.NEGATIVE_INFINITY), Csv.dbl(r, 5, Double.POSITIVE_INFINITY),
                    Csv.intg(r, 6, 60), Csv.intg(r, 7, 60), Csv.dbl(r, 8, 0.2), Csv.bool(r, 9, true));
        }
    };

    public static final RowCodec<QcTarget> QC_TARGET = new RowCodec<>() {
        @Override
        public List<String> header() {
            return List.of("id", "test_code", "instrument_id", "level", "reagent_lot",
                    "target_mean", "target_sd", "active");
        }

        @Override
        public List<String> toRow(QcTarget v) {
            return List.of(Csv.fmt(v.id()), Csv.fmt(v.testCode()), Csv.fmt(v.instrumentId()),
                    Csv.fmt(v.level()), Csv.fmt(v.reagentLot()),
                    Csv.fmt(v.targetMean()), Csv.fmt(v.targetSd()), Csv.fmt(v.active()));
        }

        @Override
        public QcTarget fromRow(List<String> r) {
            return new QcTarget(Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2), Csv.str(r, 3),
                    Csv.str(r, 4), Csv.dbl(r, 5, Double.NaN), Csv.dbl(r, 6, Double.NaN),
                    Csv.bool(r, 7, true));
        }
    };
}
