package com.vms.entity;

public enum MaintenanceStatus {
    SCHEDULED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    /** Completed and cancelled records are history: their status can no longer change. */
    public boolean isFinal() {
        return this == COMPLETED || this == CANCELLED;
    }
}
