package com.digiantaksh.labanomaly.api;

import java.time.Instant;

/** The single error shape every failing endpoint returns. */
public record ApiError(int status, String error, String message, String path, Instant timestamp) {

    public static ApiError of(int status, String error, String message, String path) {
        return new ApiError(status, error, message == null ? "" : message, path, Instant.now());
    }
}
