package com.campusresolve.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Thrown when a non-Admin registration, profile update, or CLI provisioning attempt
 * reuses a Roll Number / ID, College Mail / Email, or Phone Number already present
 * in the encrypted database.
 */
public class DuplicateCredentialException extends RuntimeException {

    private final Map<String, String> fieldConflicts;

    public DuplicateCredentialException(String message, Map<String, String> fieldConflicts) {
        super(message);
        this.fieldConflicts = fieldConflicts != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(fieldConflicts))
                : Map.of();
    }

    public Map<String, String> getFieldConflicts() {
        return fieldConflicts;
    }
}
