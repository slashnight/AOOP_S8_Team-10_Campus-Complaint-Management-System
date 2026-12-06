package com.campusresolve.exception;

/**
 * Represents a recoverable external NLP / LLM REST API failure so callers
 * can degrade gracefully to the local deterministic Java classifier (CO4, CO6).
 */
public class ExternalNlpServiceException extends RuntimeException {
    public ExternalNlpServiceException(String message, Throwable cause) {
        super(message, cause);
    }

    public ExternalNlpServiceException(String message) {
        super(message);
    }
}
