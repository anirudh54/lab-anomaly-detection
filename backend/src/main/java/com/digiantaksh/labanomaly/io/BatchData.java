package com.digiantaksh.labanomaly.io;

import com.digiantaksh.labanomaly.model.QcResult;
import com.digiantaksh.labanomaly.model.SampleResult;

import java.util.List;

/** One parsed batch file: its patient samples and its QC points, plus where it came from. */
public record BatchData(
        String batchId,
        String sourceName,
        List<SampleResult> samples,
        List<QcResult> qcResults) {

    public BatchData {
        samples = samples == null ? List.of() : List.copyOf(samples);
        qcResults = qcResults == null ? List.of() : List.copyOf(qcResults);
    }

    public int totalRows() {
        return samples.size() + qcResults.size();
    }

    /** Distinct test codes present across both samples and QC, in encounter order. */
    public List<String> testCodes() {
        return java.util.stream.Stream
                .concat(samples.stream().map(SampleResult::testCode), qcResults.stream().map(QcResult::testCode))
                .filter(t -> t != null && !t.isBlank())
                .distinct()
                .toList();
    }
}
