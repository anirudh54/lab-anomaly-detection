package com.digiantaksh.labanomaly.model;

/**
 * How a test's patient values are handled in trend space.
 *
 * <p>LINEAR tests normalize as a plain ratio to the stratum reference; LOG tests normalize as
 * the natural log of that ratio, which is also where a clinically meaningful bias is applied
 * additively rather than multiplicatively (see {@code ArlSimulator}).
 */
public enum Transform {
    LINEAR, LOG;

    public static Transform parse(String raw) {
        if (raw == null || raw.isBlank()) return LINEAR;
        return "LOG".equalsIgnoreCase(raw.trim()) ? LOG : LINEAR;
    }
}
