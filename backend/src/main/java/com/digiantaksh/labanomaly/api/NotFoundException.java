package com.digiantaksh.labanomaly.api;

/** Thrown when an addressed resource — a config row, a batch report — does not exist. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
