package com.digiantaksh.labanomaly.ledger;

import com.digiantaksh.labanomaly.model.QcPoint;

import java.util.List;

/** Codec for {@code data/qc_history/&lt;TEST&gt;__&lt;INSTRUMENT&gt;__&lt;LEVEL&gt;.csv}. */
public final class QcPointCodec implements RowCodec<QcPoint> {

    @Override
    public List<String> header() {
        return List.of("point_id", "batch_id", "qc_id", "test_code", "instrument_id", "level",
                "reagent_lot", "value", "z_score", "observed_at", "created_at");
    }

    @Override
    public List<String> toRow(QcPoint p) {
        return List.of(
                Csv.fmt(p.pointId()), Csv.fmt(p.batchId()), Csv.fmt(p.qcId()), Csv.fmt(p.testCode()),
                Csv.fmt(p.instrumentId()), Csv.fmt(p.level()), Csv.fmt(p.reagentLot()),
                Csv.fmt(p.value()), Csv.fmt(p.zScore()), Csv.fmt(p.observedAt()), Csv.fmt(p.createdAt()));
    }

    @Override
    public QcPoint fromRow(List<String> r) {
        return new QcPoint(
                Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2), Csv.str(r, 3), Csv.str(r, 4),
                Csv.str(r, 5), Csv.str(r, 6), Csv.dbl(r, 7, Double.NaN), Csv.dbl(r, 8, Double.NaN),
                Csv.instant(r, 9), Csv.instant(r, 10));
    }
}
