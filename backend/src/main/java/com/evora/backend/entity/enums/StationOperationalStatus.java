package com.evora.backend.entity.enums;

/**
 * Operational state of a charging station.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum StationOperationalStatus {
    OPERATIONAL,
    MAINTENANCE,
    OFFLINE,
    PLANNED,
    UNKNOWN
}
