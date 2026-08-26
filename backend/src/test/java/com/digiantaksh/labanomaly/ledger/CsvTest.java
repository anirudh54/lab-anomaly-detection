package com.digiantaksh.labanomaly.ledger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvTest {

    @Test
    @DisplayName("fields containing commas, quotes and newlines survive a write/read round trip")
    void roundTripsAwkwardFields() {
        List<String> fields = List.of("plain", "has,comma", "has\"quote", "has\nnewline", "");
        assertEquals(fields, Csv.parseLine(Csv.toLine(fields)));
    }

    @Test
    @DisplayName("only fields that need quoting get quoted")
    void quotesOnlyWhenNecessary() {
        assertEquals("plain", Csv.escape("plain"));
        assertEquals("\"has,comma\"", Csv.escape("has,comma"));
        assertEquals("\"has\"\"quote\"", Csv.escape("has\"quote"));
    }

    @Test
    @DisplayName("a trailing empty field is preserved rather than dropped")
    void keepsTrailingEmptyField() {
        assertEquals(List.of("a", "b", ""), Csv.parseLine("a,b,"));
    }

    @Test
    @DisplayName("reading past the end of a short row yields blanks, not an exception")
    void toleratesShortRows() {
        List<String> row = Csv.parseLine("a,b");
        assertEquals("", Csv.str(row, 9));
        assertNull(Csv.strOrNull(row, 9));
        assertEquals(7, Csv.intg(row, 9, 7));
        assertNull(Csv.dblOrNull(row, 9));
    }

    @Test
    @DisplayName("unparseable numbers fall back rather than throwing, so one bad row cannot kill a ledger read")
    void fallsBackOnBadNumbers() {
        List<String> row = Csv.parseLine("not-a-number,also-bad");
        assertEquals(-1.0, Csv.dbl(row, 0, -1.0));
        assertEquals(3, Csv.intg(row, 1, 3));
    }

    @Test
    @DisplayName("semicolon-delimited instrument flags parse and normalize to upper case")
    void parsesSemicolonFlags() {
        assertEquals(List.of("H", "I"), Csv.semis("h; i"));
        assertTrue(Csv.semis("").isEmpty());
        assertTrue(Csv.semis(null).isEmpty());
    }

    @Test
    @DisplayName("whole doubles format without a trailing .0 so ledgers stay readable")
    void formatsWholeDoublesCleanly() {
        assertEquals("95", Csv.fmt(95.0d));
        assertEquals("", Csv.fmt(null));
        assertEquals("", Csv.fmt(Double.NaN));
    }
}
