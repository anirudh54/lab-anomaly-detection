package com.digiantaksh.labanomaly.ledger;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal RFC4180-style CSV field handling, shared by the ledgers, the config tables and the
 * batch file reader. Deliberately dependency-free: the ledger format is part of this system's
 * contract, so it is worth owning the parse rather than inheriting someone else's edge cases.
 */
public final class Csv {

    private Csv() {}

    /** Splits one CSV line into fields, honouring double-quoted fields and {@code ""} escapes. */
    public static List<String> parseLine(String line) {
        List<String> out = new ArrayList<>();
        if (line == null) return out;
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                out.add(field.toString());
                field.setLength(0);
            } else {
                field.append(c);
            }
        }
        out.add(field.toString());
        return out;
    }

    /** Joins fields into one CSV line, quoting only where a field actually needs it. */
    public static String toLine(List<String> fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(escape(fields.get(i)));
        }
        return sb.toString();
    }

    public static String escape(String raw) {
        String v = raw == null ? "" : raw;
        boolean needsQuote = v.indexOf(',') >= 0 || v.indexOf('"') >= 0
                || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0;
        if (!needsQuote) return v;
        return '"' + v.replace("\"", "\"\"") + '"';
    }

    // -- null-tolerant field readers -------------------------------------------------------

    public static String str(List<String> f, int i) {
        if (i < 0 || i >= f.size()) return "";
        String v = f.get(i);
        return v == null ? "" : v.trim();
    }

    public static String strOrNull(List<String> f, int i) {
        String v = str(f, i);
        return v.isEmpty() ? null : v;
    }

    public static double dbl(List<String> f, int i, double fallback) {
        String v = str(f, i);
        if (v.isEmpty()) return fallback;
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static Double dblOrNull(List<String> f, int i) {
        String v = str(f, i);
        if (v.isEmpty()) return null;
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int intg(List<String> f, int i, int fallback) {
        String v = str(f, i);
        if (v.isEmpty()) return fallback;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static boolean bool(List<String> f, int i, boolean fallback) {
        String v = str(f, i);
        if (v.isEmpty()) return fallback;
        return v.equalsIgnoreCase("true") || v.equalsIgnoreCase("y") || v.equalsIgnoreCase("yes") || v.equals("1");
    }

    public static Instant instant(List<String> f, int i) {
        String v = str(f, i);
        if (v.isEmpty()) return null;
        try {
            return Instant.parse(v);
        } catch (Exception e) {
            try {
                return LocalDate.parse(v).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
            } catch (Exception e2) {
                return null;
            }
        }
    }

    public static LocalDate date(List<String> f, int i) {
        String v = str(f, i);
        if (v.isEmpty()) return null;
        try {
            return LocalDate.parse(v);
        } catch (Exception e) {
            return null;
        }
    }

    public static String fmt(Object value) {
        if (value == null) return "";
        if (value instanceof Double d) {
            if (d.isNaN() || d.isInfinite()) return "";
            if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.valueOf(d.longValue());
            return String.valueOf(d);
        }
        return String.valueOf(value);
    }

    /** Semicolon-delimited multi-value field (used for {@code instrument_flags}). */
    public static List<String> semis(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(";")) {
            String p = part.trim();
            if (!p.isEmpty()) out.add(p.toUpperCase());
        }
        return out;
    }

    public static String joinSemis(List<String> values) {
        return values == null || values.isEmpty() ? "" : String.join(";", values);
    }
}
