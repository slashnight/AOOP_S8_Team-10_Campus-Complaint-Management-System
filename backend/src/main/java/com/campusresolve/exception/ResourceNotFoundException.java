package com.campusresolve.exception;

/**
 * Thrown when a requested domain resource (ComplaintTicket, UserAccount, etc.) does not exist (CO4).
 */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
