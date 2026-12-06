package com.campusresolve.domain.observer;

/**
 * Observer Pattern contract decoupling ticket state updates from automated
 * student/teacher notifications, encrypted vault syncing, and audit logging (CO3).
 */
public interface TicketLifecycleObserver {
    void onTicketEvent(TicketLifecycleEvent event);
}
