package com.digiantaksh.labanomaly.pipeline;

import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.RuleExecution;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Everything one {@code process} run produced, for the CLI to print and the API to serialize. */
public record BatchResult(
        String batchId,
        String sourceName,
        int sampleCount,
        int qcCount,
        int trendPointsAdded,
        List<Flag> flags,
        List<RuleExecution> executions,
        Path reportPath) {

    public BatchResult {
        flags = flags == null ? List.of() : List.copyOf(flags);
        executions = executions == null ? List.of() : List.copyOf(executions);
    }

    public Map<String, Long> flagsByRule() {
        return flags.stream().collect(java.util.stream.Collectors.groupingBy(
                Flag::ruleCode, java.util.LinkedHashMap::new, java.util.stream.Collectors.counting()));
    }

    public Map<String, Long> executionsByOutcome() {
        return executions.stream().collect(java.util.stream.Collectors.groupingBy(
                e -> String.valueOf(e.outcome()), java.util.LinkedHashMap::new, java.util.stream.Collectors.counting()));
    }
}
