package com.digiantaksh.labanomaly.ledger;

import com.digiantaksh.labanomaly.model.Baseline;

import java.util.List;

/** Codec for {@code data/baselines/&lt;TEST&gt;__&lt;INSTRUMENT&gt;__&lt;LOT&gt;.csv}. */
public final class BaselineCodec implements RowCodec<Baseline> {

    @Override
    public List<String> header() {
        return List.of("baseline_id", "test_code", "instrument_id", "reagent_lot", "center",
                "sigma", "control_limit_z", "window_size", "arl0", "arl1", "detect_bias",
                "method", "effective_from", "created_at", "source");
    }

    @Override
    public List<String> toRow(Baseline b) {
        return List.of(
                Csv.fmt(b.baselineId()), Csv.fmt(b.testCode()), Csv.fmt(b.instrumentId()),
                Csv.fmt(b.reagentLot()), Csv.fmt(b.center()), Csv.fmt(b.sigma()),
                Csv.fmt(b.controlLimitZ()), Csv.fmt(b.windowSize()), Csv.fmt(b.arl0()),
                Csv.fmt(b.arl1()), Csv.fmt(b.detectBias()), Csv.fmt(b.method()),
                Csv.fmt(b.effectiveFrom()), Csv.fmt(b.createdAt()), Csv.fmt(b.source()));
    }

    @Override
    public Baseline fromRow(List<String> r) {
        return new Baseline(
                Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2), Csv.str(r, 3),
                Csv.dbl(r, 4, 0), Csv.dbl(r, 5, 0), Csv.dbl(r, 6, 3), Csv.intg(r, 7, 0),
                Csv.dbl(r, 8, 0), Csv.dbl(r, 9, 0), Csv.dbl(r, 10, 0),
                Csv.str(r, 11), Csv.instant(r, 12), Csv.instant(r, 13), Csv.str(r, 14));
    }
}
