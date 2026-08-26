package com.digiantaksh.labanomaly.api;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.UncheckedIOException;

/**
 * Turns the exceptions this system actually throws into useful responses.
 *
 * <p>The distinction that matters here is between a caller's mistake and a config gap. A missing
 * trend config or stratum reference is an {@link IllegalStateException} from deep in the pipeline
 * and is genuinely the operator's to fix, so it comes back as 422 with the message intact rather
 * than as an opaque 500 — the message names the exact table and key that needs a row.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> badRequest(IllegalArgumentException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", e.getMessage(), request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> missingParameter(MissingServletRequestParameterException e,
                                                     HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", e.getMessage(), request);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> notFound(NotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, "Not Found", e.getMessage(), request);
    }

    /** A config gap the operator must close, not a malformed request. */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> unprocessable(IllegalStateException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable Entity", e.getMessage(), request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> tooLarge(MaxUploadSizeExceededException e, HttpServletRequest request) {
        return respond(HttpStatus.PAYLOAD_TOO_LARGE, "Payload Too Large",
                "Uploaded file exceeds the configured limit", request);
    }

    @ExceptionHandler(UncheckedIOException.class)
    public ResponseEntity<ApiError> io(UncheckedIOException e, HttpServletRequest request) {
        log.error("Ledger or file I/O failed for {}", request.getRequestURI(), e);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", e.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception e, HttpServletRequest request) {
        log.error("Unhandled exception for {}", request.getRequestURI(), e);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                e.getClass().getSimpleName() + ": " + e.getMessage(), request);
    }

    private ResponseEntity<ApiError> respond(HttpStatus status, String error, String message,
                                             HttpServletRequest request) {
        return ResponseEntity.status(status)
                .body(ApiError.of(status.value(), error, message, request.getRequestURI()));
    }
}
