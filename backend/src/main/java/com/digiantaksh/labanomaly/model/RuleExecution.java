package com.digiantaksh.labanomaly.model;

import java.time.Instant;

/**
 * One row of the audit trail: every check that ran, pass or fail, including checks that were
 * skipped along with the reason (e.g. "insufficient volume", "missing date of birth").
 */
public record RuleExecution(
        String executionId,
        String batchId,
        String subjectId,
        String testCode,
        String ruleCode,
        Outcome outcome,
        String detail,
        Instant createdAt) {
}
