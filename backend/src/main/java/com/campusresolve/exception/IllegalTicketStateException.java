package com.campusresolve.exception;

/**
 * Thrown when an operation attempts an illegal ticket lifecycle transition
 * (e.g., editing, reassigning, or rolling back a closed RESOLVED complaint) (CO1, CO3, CO4).
 */
public class IllegalTicketStateException extends RuntimeException {
    private final String ticketCode;
    private final String currentState;
    private final String attemptedAction;

    public IllegalTicketStateException(String ticketCode, String currentState, String attemptedAction, String message) {
        super(message);
        this.ticketCode = ticketCode;
        this.currentState = currentState;
        this.attemptedAction = attemptedAction;
    }

    public String getTicketCode() { return ticketCode; }
    public String getCurrentState() { return currentState; }
    public String getAttemptedAction() { return attemptedAction; }
}
