package com.digiantaksh.labanomaly.config;

import com.digiantaksh.labanomaly.model.QcTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditableCsvTableTest {

    @TempDir
    Path tmp;

    private EditableCsvTable<QcTarget> table;

    @BeforeEach
    void setUp() {
        table = new EditableCsvTable<>(
                tmp.resolve("qc_targets.csv"),
                ConfigCodecs.QC_TARGET,
                QcTarget::id,
                (v, id) -> new QcTarget(id, v.testCode(), v.instrumentId(), v.level(), v.reagentLot(),
                        v.targetMean(), v.targetSd(), v.active()));
    }

    private static QcTarget target(String id, double mean) {
        return new QcTarget(id, "GLUCOSE", "INSTR1", "LEVEL1", "", mean, 2.5, true);
    }

    @Test
    @DisplayName("insert assigns an id when the caller supplies none")
    void assignsIdOnInsert() {
        QcTarget stored = table.insert(target("", 80));
        assertFalse(stored.id().isBlank());
        assertEquals(1, table.findAll().size());
    }

    @Test
    @DisplayName("insert keeps a caller-supplied id and rejects a duplicate")
    void rejectsDuplicateId() {
        table.insert(target("QT-1", 80));
        assertEquals("QT-1", table.findById("QT-1").orElseThrow().id());
        assertThrows(IllegalArgumentException.class, () -> table.insert(target("QT-1", 90)));
    }

    @Test
    @DisplayName("update replaces the row in place rather than appending a new version")
    void updatesInPlace() {
        table.insert(target("QT-1", 80));
        table.insert(target("QT-2", 240));

        QcTarget updated = table.update("QT-1", target("ignored", 85)).orElseThrow();

        assertEquals("QT-1", updated.id(), "path id wins over the body id");
        assertEquals(85, updated.targetMean());
        assertEquals(2, table.findAll().size(), "an edit must not grow the table");
        assertEquals(List.of("QT-1", "QT-2"), table.findAll().stream().map(QcTarget::id).toList());
    }

    @Test
    @DisplayName("update and delete of an unknown id report failure rather than silently succeeding")
    void unknownIdIsReported() {
        assertTrue(table.update("nope", target("nope", 1)).isEmpty());
        assertFalse(table.delete("nope"));
    }

    @Test
    @DisplayName("delete removes only the addressed row")
    void deletesOneRow() {
        table.insert(target("QT-1", 80));
        table.insert(target("QT-2", 240));

        assertTrue(table.delete("QT-1"));
        assertEquals(List.of("QT-2"), table.findAll().stream().map(QcTarget::id).toList());
    }

    @Test
    @DisplayName("every mutation leaves exactly one header row and no temp files")
    void rewriteKeepsFileWellFormed() throws Exception {
        table.insert(target("QT-1", 80));
        table.update("QT-1", target("QT-1", 85));
        table.insert(target("QT-2", 240));
        table.delete("QT-1");

        List<String> lines = Files.readAllLines(table.path());
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).startsWith("id,test_code"));

        try (var stream = Files.list(tmp)) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test
    @DisplayName("ensureExists creates an empty table with just its header")
    void ensureExistsCreatesHeaderOnly() throws Exception {
        table.ensureExists();
        assertEquals(1, Files.readAllLines(table.path()).size());
        assertTrue(table.findAll().isEmpty());
    }
}
