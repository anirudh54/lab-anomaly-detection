package com.digiantaksh.labanomaly.io;

import com.digiantaksh.labanomaly.model.Flag;
import com.digiantaksh.labanomaly.model.RuleExecution;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the reviewer-facing {@code .xlsx} summary for one batch.
 *
 * <p>Three sheets: a Summary with the counts a reviewer triages by, every Flag raised, and the
 * full Rule Executions audit for the batch — including the checks that were skipped and why,
 * which is usually the first thing someone asks about when a batch produces fewer flags than
 * expected.
 */
public final class ReportGenerator {

    public Path write(Path reportsDir, String batchId, List<Flag> flags, List<RuleExecution> executions) {
        try {
            Files.createDirectories(reportsDir);
            Path out = reportsDir.resolve(batchId + "_flags.xlsx");
            try (OutputStream os = Files.newOutputStream(out)) {
                write(os, batchId, flags, executions);
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed writing report for batch " + batchId, e);
        }
    }

    /** Stream overload, so the API can hand the workbook straight back in an HTTP response. */
    public void write(OutputStream os, String batchId, List<Flag> flags, List<RuleExecution> executions) {
        try (Workbook wb = new XSSFWorkbook()) {
            CellStyle header = headerStyle(wb);
            CellStyle title = titleStyle(wb);

            writeSummary(wb.createSheet("Summary"), batchId, flags, executions, title, header);
            writeFlags(wb.createSheet("Flags"), flags, header);
            writeExecutions(wb.createSheet("Rule Executions"), executions, header);

            wb.write(os);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed generating report workbook for " + batchId, e);
        }
    }

    private void writeSummary(Sheet sheet, String batchId, List<Flag> flags,
                              List<RuleExecution> executions, CellStyle title, CellStyle header) {
        int r = 0;
        Row t = sheet.createRow(r++);
        cell(t, 0, "Lab Anomaly Detection — Batch Flag Summary", title);
        r++;

        r = kv(sheet, r, "Batch ID", batchId);
        r = kv(sheet, r, "Flags raised", String.valueOf(flags.size()));
        r = kv(sheet, r, "Checks executed", String.valueOf(executions.size()));
        r++;

        Map<String, Integer> bySeverity = new LinkedHashMap<>();
        Map<String, Integer> byRule = new LinkedHashMap<>();
        Map<String, Integer> byTier = new LinkedHashMap<>();
        for (Flag f : flags) {
            bySeverity.merge(String.valueOf(f.severity()), 1, Integer::sum);
            byRule.merge(f.ruleCode(), 1, Integer::sum);
            byTier.merge(String.valueOf(f.tier()), 1, Integer::sum);
        }
        Map<String, Integer> byOutcome = new LinkedHashMap<>();
        for (RuleExecution e : executions) {
            byOutcome.merge(String.valueOf(e.outcome()), 1, Integer::sum);
        }

        r = section(sheet, r, "Flags by tier", byTier, header);
        r = section(sheet, r, "Flags by severity", bySeverity, header);
        r = section(sheet, r, "Flags by rule", byRule, header);
        section(sheet, r, "Checks by outcome", byOutcome, header);

        sheet.setColumnWidth(0, 34 * 256);
        sheet.setColumnWidth(1, 24 * 256);
    }

    private int section(Sheet sheet, int startRow, String label, Map<String, Integer> counts, CellStyle header) {
        int r = startRow;
        Row h = sheet.createRow(r++);
        cell(h, 0, label, header);
        cell(h, 1, "Count", header);
        if (counts.isEmpty()) {
            Row row = sheet.createRow(r++);
            cell(row, 0, "(none)", null);
        } else {
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                Row row = sheet.createRow(r++);
                cell(row, 0, e.getKey(), null);
                numeric(row, 1, e.getValue());
            }
        }
        return r + 1;
    }

    private void writeFlags(Sheet sheet, List<Flag> flags, CellStyle header) {
        String[] cols = {"Flag ID", "Subject", "Test", "Tier", "Rule", "Severity", "Message",
                "Observed", "Expected Low", "Expected High", "Instrument", "Raised At"};
        Row h = sheet.createRow(0);
        for (int i = 0; i < cols.length; i++) cell(h, i, cols[i], header);

        int r = 1;
        for (Flag f : flags) {
            Row row = sheet.createRow(r++);
            cell(row, 0, f.flagId(), null);
            cell(row, 1, f.subjectId(), null);
            cell(row, 2, f.testCode(), null);
            cell(row, 3, String.valueOf(f.tier()), null);
            cell(row, 4, f.ruleCode(), null);
            cell(row, 5, String.valueOf(f.severity()), null);
            cell(row, 6, f.message(), null);
            numeric(row, 7, f.observedValue());
            numeric(row, 8, f.expectedLow());
            numeric(row, 9, f.expectedHigh());
            cell(row, 10, f.instrumentId(), null);
            cell(row, 11, f.createdAt() == null ? "" : f.createdAt().toString(), null);
        }
        autosize(sheet, cols.length);
        if (r > 1) sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, r - 1, 0, cols.length - 1));
    }

    private void writeExecutions(Sheet sheet, List<RuleExecution> executions, CellStyle header) {
        String[] cols = {"Execution ID", "Subject", "Test", "Rule", "Outcome", "Detail", "Ran At"};
        Row h = sheet.createRow(0);
        for (int i = 0; i < cols.length; i++) cell(h, i, cols[i], header);

        int r = 1;
        for (RuleExecution e : executions) {
            Row row = sheet.createRow(r++);
            cell(row, 0, e.executionId(), null);
            cell(row, 1, e.subjectId(), null);
            cell(row, 2, e.testCode(), null);
            cell(row, 3, e.ruleCode(), null);
            cell(row, 4, String.valueOf(e.outcome()), null);
            cell(row, 5, e.detail(), null);
            cell(row, 6, e.createdAt() == null ? "" : e.createdAt().toString(), null);
        }
        autosize(sheet, cols.length);
        if (r > 1) sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, r - 1, 0, cols.length - 1));
    }

    private int kv(Sheet sheet, int rowIdx, String key, String value) {
        Row row = sheet.createRow(rowIdx);
        cell(row, 0, key, null);
        cell(row, 1, value, null);
        return rowIdx + 1;
    }

    private static void cell(Row row, int col, String value, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(value == null ? "" : value);
        if (style != null) c.setCellStyle(style);
    }

    private static void numeric(Row row, int col, Number value) {
        Cell c = row.createCell(col);
        if (value != null) c.setCellValue(value.doubleValue());
    }

    private static void autosize(Sheet sheet, int columns) {
        for (int i = 0; i < columns; i++) {
            sheet.autoSizeColumn(i);
            int width = sheet.getColumnWidth(i);
            sheet.setColumnWidth(i, Math.min(Math.max(width, 12 * 256), 60 * 256));
        }
    }

    private static CellStyle headerStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        Font f = wb.createFont();
        f.setBold(true);
        s.setFont(f);
        s.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setBorderBottom(BorderStyle.THIN);
        return s;
    }

    private static CellStyle titleStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        Font f = wb.createFont();
        f.setBold(true);
        f.setFontHeightInPoints((short) 14);
        s.setFont(f);
        return s;
    }
}
