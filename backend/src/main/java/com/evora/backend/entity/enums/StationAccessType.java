package com.evora.backend.entity.enums;

/**
 * Who may use a charging station.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum StationAccessType {
    PUBLIC,
    SEMI_PUBLIC,
    PRIVATE,
    RESTRICTED
}
