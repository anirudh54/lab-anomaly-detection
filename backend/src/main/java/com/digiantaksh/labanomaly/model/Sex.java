package com.digiantaksh.labanomaly.model;

/** Patient sex as carried on a sample row. {@link #UNKNOWN} covers blank/unparseable input. */
public enum Sex {
    MALE, FEMALE, UNKNOWN;

    public static Sex parse(String raw) {
        if (raw == null || raw.isBlank()) return UNKNOWN;
        return switch (raw.trim().toUpperCase()) {
            case "M", "MALE" -> MALE;
            case "F", "FEMALE" -> FEMALE;
            default -> UNKNOWN;
        };
    }

    /** True when this sex matches a stratum's sex selector ({@code ANY} strata use {@link #UNKNOWN}). */
    public boolean matches(String stratumSex) {
        if (stratumSex == null || stratumSex.isBlank() || "ANY".equalsIgnoreCase(stratumSex)) return true;
        return name().equalsIgnoreCase(stratumSex.trim());
    }
}
