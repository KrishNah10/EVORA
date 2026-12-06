package com.evora.backend.entity.enums;

/**
 * Lifecycle status of a charging session.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum ChargingSessionStatus {
    PLANNED,
    IN_PROGRESS,
    COMPLETED,
    ABORTED,
    FAILED
}
