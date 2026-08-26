package com.digiantaksh.labanomaly.io;

import com.digiantaksh.labanomaly.ledger.Csv;
import com.digiantaksh.labanomaly.model.QcResult;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.Sex;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads a batch file in either supported shape.
 *
 * <p><strong>CSV</strong> — one file, rows discriminated by a {@code record_type} column
 * ({@code SAMPLE} or {@code QC}).
 *
 * <p><strong>Excel</strong> — a workbook with a {@code Samples} sheet and/or a {@code QC} sheet;
 * the sheet itself is the discriminator, so no {@code record_type} column is needed and each
 * sheet only has to carry its own relevant columns.
 *
 * <p>Both paths are header-driven: columns are located by name, not by position, so column order
 * in the incoming file does not matter.
 */
public final class BatchFileReader {

    public BatchData read(Path file, String batchId) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".xlsx") || name.endsWith(".xls")) {
                try (InputStream in = Files.newInputStream(file)) {
                    return readExcel(in, batchId, file.getFileName().toString());
                }
            }
            return readCsv(Files.readAllLines(file, StandardCharsets.UTF_8), batchId, file.getFileName().toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading batch file " + file, e);
        }
    }

    /** Stream overload, used by the API where the batch arrives as an upload rather than a path. */
    public BatchData read(InputStream in, String originalName, String batchId) {
        String name = originalName == null ? "" : originalName.toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".xlsx") || name.endsWith(".xls")) {
                return readExcel(in, batchId, originalName);
            }
            List<String> lines = new ArrayList<>();
            try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) lines.add(line);
            }
            return readCsv(lines, batchId, originalName);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading uploaded batch " + originalName, e);
        }
    }

    // -- CSV ------------------------------------------------------------------------------

    BatchData readCsv(List<String> lines, String batchId, String sourceName) {
        List<SampleResult> samples = new ArrayList<>();
        List<QcResult> qcResults = new ArrayList<>();
        if (lines.isEmpty()) return new BatchData(batchId, sourceName, samples, qcResults);

        Map<String, Integer> idx = headerIndex(Csv.parseLine(lines.get(0)));
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.isBlank()) continue;
            List<String> f = Csv.parseLine(line);
            String recordType = get(f, idx, "record_type").toUpperCase();
            if (recordType.isEmpty()) {
                // No discriminator: treat a row carrying a level as QC, otherwise as a sample.
                recordType = get(f, idx, "level").isEmpty() ? "SAMPLE" : "QC";
            }
            if ("QC".equals(recordType)) {
                qcResults.add(toQc(f, idx));
            } else {
                samples.add(toSample(f, idx));
            }
        }
        return new BatchData(batchId, sourceName, samples, qcResults);
    }

    private SampleResult toSample(List<String> f, Map<String, Integer> idx) {
        return new SampleResult(
                get(f, idx, "sample_id"),
                get(f, idx, "test_code").toUpperCase(),
                dbl(f, idx, "value", Double.NaN),
                (int) dbl(f, idx, "repeat_count", 1),
                dbl(f, idx, "dilution_factor", 1),
                get(f, idx, "instrument_id"),
                get(f, idx, "reagent_lot"),
                parseDate(get(f, idx, "date_of_birth")),
                Sex.parse(get(f, idx, "sex")),
                Csv.semis(get(f, idx, "instrument_flags")),
                parseInstant(get(f, idx, "timestamp")));
    }

    private QcResult toQc(List<String> f, Map<String, Integer> idx) {
        String id = get(f, idx, "qc_id");
        if (id.isEmpty()) id = get(f, idx, "sample_id");
        return new QcResult(
                id,
                get(f, idx, "test_code").toUpperCase(),
                dbl(f, idx, "value", Double.NaN),
                get(f, idx, "level").toUpperCase(),
                get(f, idx, "instrument_id"),
                get(f, idx, "reagent_lot"),
                parseInstant(get(f, idx, "timestamp")));
    }

    // -- Excel ----------------------------------------------------------------------------

    BatchData readExcel(InputStream in, String batchId, String sourceName) throws IOException {
        List<SampleResult> samples = new ArrayList<>();
        List<QcResult> qcResults = new ArrayList<>();

        try (Workbook wb = WorkbookFactory.create(in)) {
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                String sheetName = sheet.getSheetName() == null ? "" : sheet.getSheetName().trim();
                boolean isQcSheet = sheetName.equalsIgnoreCase("QC");
                boolean isSampleSheet = sheetName.equalsIgnoreCase("Samples") || sheetName.equalsIgnoreCase("Sample");
                if (!isQcSheet && !isSampleSheet) continue;

                Row headerRow = sheet.getRow(sheet.getFirstRowNum());
                if (headerRow == null) continue;
                Map<String, Integer> idx = headerIndex(cellsOf(headerRow));

                for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) continue;
                    List<String> f = cellsOf(row);
                    if (f.stream().allMatch(v -> v == null || v.isBlank())) continue;
                    if (isQcSheet) {
                        qcResults.add(toQc(f, idx));
                    } else {
                        samples.add(toSample(f, idx));
                    }
                }
            }
        }
        return new BatchData(batchId, sourceName, samples, qcResults);
    }

    private static List<String> cellsOf(Row row) {
        List<String> out = new ArrayList<>();
        int last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            out.add(cellString(row.getCell(c)));
        }
        return out;
    }

    private static String cellString(Cell cell) {
        if (cell == null) return "";
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue().trim();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    LocalDateTime dt = cell.getLocalDateTimeCellValue();
                    // A midnight-exact cell is a date (DOB); anything else is a timestamp.
                    yield dt.toLocalTime().equals(java.time.LocalTime.MIDNIGHT)
                            ? dt.toLocalDate().toString()
                            : dt.toInstant(ZoneOffset.UTC).toString();
                }
                double d = cell.getNumericCellValue();
                yield d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf((long) d) : String.valueOf(d);
            }
            default -> "";
        };
    }

    // -- shared helpers -------------------------------------------------------------------

    private static Map<String, Integer> headerIndex(List<String> header) {
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String key = header.get(i);
            if (key == null) continue;
            key = key.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
            if (!key.isEmpty()) idx.putIfAbsent(key, i);
        }
        return idx;
    }

    private static String get(List<String> f, Map<String, Integer> idx, String column) {
        Integer i = idx.get(column);
        if (i == null || i >= f.size()) return "";
        String v = f.get(i);
        return v == null ? "" : v.trim();
    }

    private static double dbl(List<String> f, Map<String, Integer> idx, String column, double fallback) {
        String v = get(f, idx, column);
        if (v.isEmpty()) return fallback;
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception e) {
            try {
                return Instant.parse(raw.trim()).atZone(ZoneOffset.UTC).toLocalDate();
            } catch (Exception e2) {
                return null;
            }
        }
    }

    private static Instant parseInstant(String raw) {
        if (raw == null || raw.isBlank()) return Instant.now();
        try {
            return Instant.parse(raw.trim());
        } catch (Exception e) {
            try {
                return LocalDateTime.parse(raw.trim()).toInstant(ZoneOffset.UTC);
            } catch (Exception e2) {
                try {
                    return LocalDate.parse(raw.trim()).atStartOfDay(ZoneOffset.UTC).toInstant();
                } catch (Exception e3) {
                    return Instant.now();
                }
            }
        }
    }
}
