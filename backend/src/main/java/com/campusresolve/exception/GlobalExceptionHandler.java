package com.campusresolve.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Centralized structured exception boundary (CO4 — Failure as a First-Class Design Concern).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(IllegalTicketStateException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalTicketState(
            IllegalTicketStateException ex, HttpServletRequest request) {
        Map<String, String> details = new LinkedHashMap<>();
        if (ex.getTicketCode() != null) details.put("ticketCode", ex.getTicketCode());
        if (ex.getCurrentState() != null) details.put("currentState", ex.getCurrentState());
        if (ex.getAttemptedAction() != null) details.put("attemptedAction", ex.getAttemptedAction());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of(409, "ILLEGAL_TICKET_STATE", ex.getMessage(), request.getRequestURI(), details));
    }

    @ExceptionHandler(DuplicateCredentialException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateCredential(
            DuplicateCredentialException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of(
                        409,
                        "CREDENTIAL_ALREADY_IN_USE",
                        ex.getMessage(),
                        request.getRequestURI(),
                        ex.getFieldConflicts()
                ));
    }

    @ExceptionHandler(ResolutionProofMissingException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingProof(
            ResolutionProofMissingException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiErrorResponse.of(400, "RESOLUTION_PROOF_REQUIRED", ex.getMessage(), request.getRequestURI()));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
            ResourceNotFoundException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiErrorResponse.of(404, "RESOURCE_NOT_FOUND", ex.getMessage(), request.getRequestURI()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleBadArgument(
            IllegalArgumentException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiErrorResponse.of(400, "INVALID_REQUEST", ex.getMessage(), request.getRequestURI()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(err -> fieldErrors.put(err.getField(), err.getDefaultMessage()));
        String firstMsg = fieldErrors.values().stream().findFirst().orElse("Validation failed.");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiErrorResponse.of(400, "VALIDATION_FAILED", firstMsg, request.getRequestURI(), fieldErrors));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrity(
            org.springframework.dao.DataIntegrityViolationException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of(409, "DUPLICATE_RECORD",
                        "An account with these credentials already exists in this portal. Please sign in instead.",
                        request.getRequestURI()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiErrorResponse.of(403, "ACCESS_DENIED", "You do not have permission to perform this action.", request.getRequestURI()));
    }
}
