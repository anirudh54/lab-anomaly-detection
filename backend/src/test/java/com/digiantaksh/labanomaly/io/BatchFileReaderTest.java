package com.digiantaksh.labanomaly.io;

import com.digiantaksh.labanomaly.model.QcResult;
import com.digiantaksh.labanomaly.model.SampleResult;
import com.digiantaksh.labanomaly.model.Sex;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatchFileReaderTest {

    @TempDir
    Path tmp;

    private final BatchFileReader reader = new BatchFileReader();

    private static final String CSV = """
            record_type,sample_id,test_code,value,repeat_count,dilution_factor,level,instrument_id,reagent_lot,date_of_birth,sex,instrument_flags,timestamp
            SAMPLE,G001,GLUCOSE,95,1,1,,INSTR1,LOT4521,1985-05-01,MALE,,2026-08-23T09:00:00Z
            SAMPLE,G002,glucose,380,2,1,,INSTR1,LOT4521,1978-02-14,M,H;I,2026-08-23T09:04:00Z
            SAMPLE,G003,GLUCOSE,99,1,1,,INSTR1,LOT4521,,MALE,,2026-08-23T09:10:00Z
            QC,QC001,GLUCOSE,71.0,,,LEVEL1,INSTR1,LOT4521,,,,2026-08-23T08:45:00Z
            """;

    private Path writeCsv(String content) throws Exception {
        Path file = tmp.resolve("batch.csv");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    @DisplayName("record_type discriminates samples from QC rows")
    void splitsSamplesAndQc() throws Exception {
        BatchData batch = reader.read(writeCsv(CSV), "BATCH-1");

        assertEquals(3, batch.samples().size());
        assertEquals(1, batch.qcResults().size());
        assertEquals("BATCH-1", batch.batchId());
    }

    @Test
    @DisplayName("test codes and sex are normalized, and semicolon flags are split")
    void normalizesFields() throws Exception {
        SampleResult sample = reader.read(writeCsv(CSV), "BATCH-1").samples().get(1);

        assertEquals("GLUCOSE", sample.testCode());
        assertEquals(Sex.MALE, sample.sex());
        assertEquals(List.of("H", "I"), sample.instrumentFlags());
        assertEquals(2, sample.repeatCount());
        assertTrue(sample.isRepeat());
        assertFalse(sample.isDiluted());
    }

    @Test
    @DisplayName("a blank date of birth reads as absent rather than as an epoch default")
    void blankDobIsNull() throws Exception {
        SampleResult sample = reader.read(writeCsv(CSV), "BATCH-1").samples().get(2);

        assertNull(sample.dateOfBirth());
        assertFalse(sample.hasDateOfBirth());
        assertEquals(-1, sample.ageYears());
    }

    @Test
    @DisplayName("a QC row's identifier is taken from sample_id when there is no qc_id column")
    void qcIdFallsBackToSampleId() throws Exception {
        QcResult qc = reader.read(writeCsv(CSV), "BATCH-1").qcResults().get(0);

        assertEquals("QC001", qc.qcId());
        assertEquals("LEVEL1", qc.level());
        assertEquals(71.0, qc.value());
    }

    @Test
    @DisplayName("columns are located by name, so reordering the header changes nothing")
    void headerOrderDoesNotMatter() throws Exception {
        String reordered = """
                timestamp,sex,value,test_code,sample_id,record_type,date_of_birth
                2026-08-23T09:00:00Z,FEMALE,88,GLUCOSE,G009,SAMPLE,1990-03-12
                """;
        SampleResult sample = reader.read(writeCsv(reordered), "BATCH-1").samples().get(0);

        assertEquals("G009", sample.sampleId());
        assertEquals(88.0, sample.value());
        assertEquals(Sex.FEMALE, sample.sex());
        assertEquals(LocalDate.of(1990, 3, 12), sample.dateOfBirth());
    }

    @Test
    @DisplayName("age is computed at collection time, not at read time")
    void ageIsAtCollectionTime() throws Exception {
        SampleResult sample = reader.read(writeCsv(CSV), "BATCH-1").samples().get(0);

        assertEquals(41, sample.ageYears(), "born 1985-05-01, collected 2026-08-23");
    }

    @Test
    @DisplayName("an Excel workbook uses its sheet names as the discriminator, with no record_type column")
    void readsExcelSheets() throws Exception {
        Path file = tmp.resolve("batch.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream os = Files.newOutputStream(file)) {
            Sheet samples = wb.createSheet("Samples");
            writeRow(samples, 0, "sample_id", "test_code", "value", "repeat_count", "sex", "date_of_birth", "timestamp");
            writeRow(samples, 1, "G001", "GLUCOSE", "95", "1", "MALE", "1985-05-01", "2026-08-23T09:00:00Z");
            writeRow(samples, 2, "G002", "GLUCOSE", "380", "2", "MALE", "1978-02-14", "2026-08-23T09:04:00Z");

            Sheet qc = wb.createSheet("QC");
            writeRow(qc, 0, "sample_id", "test_code", "value", "level", "instrument_id", "timestamp");
            writeRow(qc, 1, "QC001", "GLUCOSE", "71.0", "LEVEL1", "INSTR1", "2026-08-23T08:45:00Z");

            wb.write(os);
        }

        BatchData batch = reader.read(file, "BATCH-XL");

        assertEquals(2, batch.samples().size());
        assertEquals(1, batch.qcResults().size());
        assertEquals("G002", batch.samples().get(1).sampleId());
        assertEquals("LEVEL1", batch.qcResults().get(0).level());
    }

    @Test
    @DisplayName("a workbook with only a Samples sheet is valid")
    void readsExcelWithOneSheet() throws Exception {
        Path file = tmp.resolve("samples-only.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream os = Files.newOutputStream(file)) {
            Sheet samples = wb.createSheet("Samples");
            writeRow(samples, 0, "sample_id", "test_code", "value", "sex", "timestamp");
            writeRow(samples, 1, "G001", "GLUCOSE", "95", "MALE", "2026-08-23T09:00:00Z");
            wb.write(os);
        }

        BatchData batch = reader.read(file, "BATCH-XL2");

        assertEquals(1, batch.samples().size());
        assertTrue(batch.qcResults().isEmpty());
    }

    @Test
    @DisplayName("an empty file yields an empty batch rather than an exception")
    void emptyFileIsEmptyBatch() throws Exception {
        BatchData batch = reader.read(writeCsv(""), "BATCH-EMPTY");

        assertEquals(0, batch.totalRows());
    }

    @Test
    @DisplayName("distinct test codes are reported across both samples and QC")
    void reportsTestCodes() throws Exception {
        String mixed = CSV + "SAMPLE,F001,FERRITIN,130,1,1,,INSTR2,LOTF900,1975-08-20,MALE,,2026-08-23T10:00:00Z\n";

        assertEquals(List.of("GLUCOSE", "FERRITIN"), reader.read(writeCsv(mixed), "B").testCodes());
    }

    @Test
    @DisplayName("a missing timestamp defaults to now rather than failing the row")
    void missingTimestampDefaults() throws Exception {
        String noTimestamp = """
                record_type,sample_id,test_code,value,sex
                SAMPLE,G001,GLUCOSE,95,MALE
                """;
        SampleResult sample = reader.read(writeCsv(noTimestamp), "B").samples().get(0);

        assertTrue(sample.timestamp().isAfter(Instant.now().minusSeconds(60)));
    }

    private static void writeRow(Sheet sheet, int rowIndex, String... values) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
