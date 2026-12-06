package com.evora.backend.entity.enums;

/**
 * Lifecycle status of a journey.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum JourneyStatus {
    PLANNED,
    ACTIVE,
    PAUSED,
    COMPLETED,
    CANCELLED,
    RECOVERED_OFFLINE
}
