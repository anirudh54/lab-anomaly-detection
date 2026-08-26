package com.digiantaksh.labanomaly.rules;

import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.Outcome;
import com.digiantaksh.labanomaly.model.RuleExecution;
import com.digiantaksh.labanomaly.model.Severity;
import com.digiantaksh.labanomaly.model.Tier;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Collects the two things every rule produces: the flags it raises and the audit row it always
 * writes, pass or fail.
 *
 * <p>The invariant worth preserving is that <em>every</em> check records an execution — a rule
 * that skipped records a SKIP with the reason, so "why did this batch not flag anything?" is
 * answerable from the ledger rather than by re-running the pipeline.
 */
public final class EvaluationSink {

    private final String batchId;
    private final List<Flag> flags = new ArrayList<>();
    private final List<RuleExecution> executions = new ArrayList<>();
    private final AtomicInteger sequence = new AtomicInteger();
    private final String runId = UUID.randomUUID().toString().substring(0, 8);

    public EvaluationSink(String batchId) {
        this.batchId = batchId;
    }

    public String batchId() {
        return batchId;
    }

    public List<Flag> flags() {
        return List.copyOf(flags);
    }

    public List<RuleExecution> executions() {
        return List.copyOf(executions);
    }

    public void pass(String subjectId, String testCode, String ruleCode, String detail) {
        record(subjectId, testCode, ruleCode, Outcome.PASS, detail);
    }

    public void skip(String subjectId, String testCode, String ruleCode, String reason) {
        record(subjectId, testCode, ruleCode, Outcome.SKIP, reason);
    }

    /** Records a FAIL execution and the flag that goes with it. */
    public Flag fail(String subjectId, String testCode, Tier tier, String ruleCode, Severity severity,
                     String message, Double observed, Double expectedLow, Double expectedHigh,
                     String instrumentId) {
        record(subjectId, testCode, ruleCode, Outcome.FAIL, message);
        Flag flag = new Flag(nextId("FLG"), batchId, subjectId, testCode, tier, ruleCode, severity,
                message, observed, expectedLow, expectedHigh, instrumentId, Instant.now());
        flags.add(flag);
        return flag;
    }

    /**
     * Records a FAIL execution without raising a flag. Used where a policy explicitly says to note
     * the condition but not to escalate it to a reviewer.
     */
    public void failSilently(String subjectId, String testCode, String ruleCode, String detail) {
        record(subjectId, testCode, ruleCode, Outcome.FAIL, detail);
    }

    private void record(String subjectId, String testCode, String ruleCode, Outcome outcome, String detail) {
        executions.add(new RuleExecution(nextId("EXE"), batchId, subjectId, testCode, ruleCode,
                outcome, detail == null ? "" : detail, Instant.now()));
    }

    private String nextId(String prefix) {
        return prefix + "-" + runId + "-" + String.format("%05d", sequence.incrementAndGet());
    }
}
