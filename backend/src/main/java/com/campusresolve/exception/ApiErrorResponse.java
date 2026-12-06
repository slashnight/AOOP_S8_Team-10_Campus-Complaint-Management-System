package com.campusresolve.exception;

import java.time.Instant;
import java.util.Map;

/**
 * Structured error response payload returned across all REST API failures (CO4).
 * Retains the `error` field for seamless frontend compatibility alongside `errorCode` and `details`.
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String errorCode,
        String error,
        String path,
        Map<String, String> details
) {
    public static ApiErrorResponse of(int status, String errorCode, String message, String path) {
        return new ApiErrorResponse(Instant.now(), status, errorCode, message, path, Map.of());
    }

    public static ApiErrorResponse of(int status, String errorCode, String message, String path, Map<String, String> details) {
        return new ApiErrorResponse(Instant.now(), status, errorCode, message, path, details);
    }
}
