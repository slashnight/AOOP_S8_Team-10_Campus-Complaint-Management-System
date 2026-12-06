package com.campusresolve.exception;

/**
 * Thrown when attempting to close/resolve a complaint without mandatory
 * diagnostic summary notes or completion photo/video proof (CO1, CO4).
 */
public class ResolutionProofMissingException extends RuntimeException {
    public ResolutionProofMissingException(String message) {
        super(message);
    }
}
