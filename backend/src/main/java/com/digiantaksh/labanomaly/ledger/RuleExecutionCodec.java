package com.digiantaksh.labanomaly.ledger;

import com.digiantaksh.labanomaly.model.Outcome;
import com.digiantaksh.labanomaly.model.RuleExecution;

import java.util.List;

/** Codec for {@code data/audit/rule_executions.csv}. */
public final class RuleExecutionCodec implements RowCodec<RuleExecution> {

    @Override
    public List<String> header() {
        return List.of("execution_id", "batch_id", "subject_id", "test_code", "rule_code",
                "outcome", "detail", "created_at");
    }

    @Override
    public List<String> toRow(RuleExecution e) {
        return List.of(
                Csv.fmt(e.executionId()), Csv.fmt(e.batchId()), Csv.fmt(e.subjectId()),
                Csv.fmt(e.testCode()), Csv.fmt(e.ruleCode()), Csv.fmt(e.outcome()),
                Csv.fmt(e.detail()), Csv.fmt(e.createdAt()));
    }

    @Override
    public RuleExecution fromRow(List<String> r) {
        return new RuleExecution(
                Csv.str(r, 0), Csv.str(r, 1), Csv.str(r, 2), Csv.str(r, 3), Csv.str(r, 4),
                Outcome.valueOf(Csv.str(r, 5)), Csv.str(r, 6), Csv.instant(r, 7));
    }
}
