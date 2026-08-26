package com.digiantaksh.labanomaly.ledger;

import com.digiantaksh.labanomaly.model.TrendPoint;

import java.util.List;

/** Codec for {@code data/trend/&lt;TEST&gt;.csv}. */
public final class TrendPointCodec implements RowCodec<TrendPoint> {

    @Override
    public List<String> header() {
        return List.of("point_id", "batch_id", "sample_id", "test_code", "instrument_id",
                "reagent_lot", "raw_value", "normalized_value", "stratum_key",
                "observed_at", "created_at");
    }

    @Override
    public List<String> toRow(TrendPoint p) {
        return List.of(
                Csv.fmt(p.pointId()), Csv.fmt(p.batchId()), Csv.fmt(p.sampleId()),
                Csv.fmt(p.testCode()), Csv.fmt(p.instrumentId()), Csv.fmt(p.reagentLot()),
                Csv.fmt(p.rawValue()), Csv.fmt(p.normalizedValue()), Csv.fmt(p.stratumKey()),
                Csv.fmt(p.observedAt()), Csv.fmt(p.createdAt()));
    }

    @Override
    public TrendPoint fromRow(List<String> r) {
        return new TrendPoint(
                Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2), Csv.str(r, 3), Csv.str(r, 4),
                Csv.str(r, 5), Csv.dbl(r, 6, Double.NaN), Csv.dbl(r, 7, Double.NaN),
                Csv.str(r, 8), Csv.instant(r, 9), Csv.instant(r, 10));
    }
}
