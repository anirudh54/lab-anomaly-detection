package com.digiantaksh.labanomaly.ledger;

import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Tier;

import java.util.List;

/** Codec for {@code data/flags/flags_log.csv}. */
public final class FlagCodec implements RowCodec<Flag> {

    @Override
    public List<String> header() {
        return List.of("flag_id", "batch_id", "subject_id", "test_code", "tier", "rule_code",
                "severity", "message", "observed_value", "expected_low", "expected_high",
                "instrument_id", "created_at");
    }

    @Override
    public List<String> toRow(Flag f) {
        return List.of(
                Csv.fmt(f.flagId()), Csv.fmt(f.batchId()), Csv.fmt(f.subjectId()), Csv.fmt(f.testCode()),
                Csv.fmt(f.tier()), Csv.fmt(f.ruleCode()), Csv.fmt(f.severity()), Csv.fmt(f.message()),
                Csv.fmt(f.observedValue()), Csv.fmt(f.expectedLow()), Csv.fmt(f.expectedHigh()),
                Csv.fmt(f.instrumentId()), Csv.fmt(f.createdAt()));
    }

    @Override
    public Flag fromRow(List<String> r) {
        return new Flag(
                Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2), Csv.str(r, 3),
                Tier.valueOf(Csv.str(r, 4)), Csv.str(r, 5),
                Severity.valueOf(Csv.str(r, 6)), Csv.str(r, 7),
                Csv.dblOrNull(r, 8), Csv.dblOrNull(r, 9), Csv.dblOrNull(r, 10),
                Csv.str(r, 11), Csv.instant(r, 12));
    }
}
